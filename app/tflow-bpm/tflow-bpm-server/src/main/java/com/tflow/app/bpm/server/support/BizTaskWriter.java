package com.tflow.app.bpm.server.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.tflow.app.bpm.server.dto.Operation;
import com.tflow.app.bpm.server.dto.OperationEnum;
import com.tflow.app.bpm.server.entity.BizTask;
import com.tflow.app.bpm.server.entity.BizTaskCandidate;
import com.tflow.app.bpm.server.entity.BpmnProcessDefNode;
import com.tflow.app.bpm.server.entity.FlowDefinition;
import com.tflow.app.bpm.server.entity.FlowVersion;
import com.tflow.app.bpm.server.entity.SysFlowInstance;
import com.tflow.app.bpm.server.mapper.sharding.BizTaskCandidateMapper;
import com.tflow.app.bpm.server.mapper.sharding.BizTaskMapper;
import com.tflow.app.bpm.server.mapper.normal.BpmnProcessDefNodeMapper;
import com.tflow.app.bpm.server.mapper.normal.FlowDefinitionMapper;
import com.tflow.app.bpm.server.mapper.normal.FlowVersionMapper;
import com.tflow.app.bpm.server.mapper.sharding.SysFlowInstanceMapper;
import com.tflow.function.common.security.UserUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.identitylink.api.IdentityLinkInfo;
import org.flowable.identitylink.api.IdentityLinkType;
import org.flowable.task.api.Task;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 把 Flowable 的任务事件落成业务任务（{@code bpm_ru_task} / {@code bpm_ru_task_candidate}）。
 *
 * <p>由 {@link BizTaskEventListener} 驱动：
 * <ul>
 *   <li>任务创建 → 写 bpm_ru_task + 候选池</li>
 *   <li>任务分配（认领）→ 补认领人、状态改成处理中</li>
 *   <li>任务完成 → 写状态、审批结果、备注</li>
 *   <li>任务被删（流程终止等）→ 还开着的标成撤销</li>
 * </ul>
 *
 * <p>候选池的来源是 {@code bpm_node_candidate}（部署时从 BPMN 解析出来的节点配置）。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class BizTaskWriter {

    /**
     * 业务单据 key 在流程变量里的可能名字
     */
    private static final String[] BUSINESS_KEY_NAMES = {"businessKey", "business_key", "bizKey"};

    /**
     * 业务类型在流程变量里的可能名字
     */
    private static final String[] BUSINESS_TYPE_NAMES = {"businessType", "business_type", "bizType"};

    /**
     * 审批动作变量名（§13.6 审批时写入）
     */
    private static final String VAR_ACTION = "action";

    /**
     * 审批备注变量名（§13.6 审批时写入）
     */
    private static final String VAR_COMMENT = "comment";

    /**
     * 节点扩展属性：候选来源类型（position 职务 / level 职级）
     */
    private static final String EXT_CANDIDATE_GROUP_TYPE = "candidateGroupType";

    /**
     * 节点扩展属性：候选来源组织类型（company 公司 / subsidiary 子公司 / topDept 顶级部门 / dept 当前部门）
     */
    private static final String EXT_CANDIDATE_GROUP_ORG_TYPE = "candidateGroupOrgType";

    /**
     * 节点扩展属性：允许的操作（userTask 上的 {@code flowable:operations}，逗号分隔）
     */
    private static final String EXT_OPERATIONS = "operations";

    /**
     * 节点扩展元素：操作配置（{@code <flowable:operation name code buttonType icon/>}，可多个）
     */
    private static final String EXT_OPERATION = "operation";

    private final BizTaskMapper bizTaskMapper;
    private final BizTaskCandidateMapper candidateMapper;
    private final BpmnProcessDefNodeMapper nodeMapper;
    private final FlowVersionMapper versionMapper;
    private final FlowDefinitionMapper definitionMapper;
    private final SysFlowInstanceMapper instanceMapper;
    private final BizActivityWriter bizActivityWriter;
    private final ObjectMapper objectMapper;
    private final SameAssigneeHandler sameAssigneeHandler;

    /**
     * 任务创建
     */
    public void onTaskCreated(Task task) {
        if (task == null || task.getId() == null) {
            return;
        }
        Date createTime = task.getCreateTime() != null ? task.getCreateTime() : new Date();

        BizTask row = new BizTask();
        row.setFlowTaskId(task.getId());
        row.setFlowProcInstId(task.getProcessInstanceId());
        row.setFlowDefId(task.getProcessDefinitionId());
        row.setTaskDefKey(task.getTaskDefinitionKey());
        row.setTaskName(task.getName());
        row.setDueTime(task.getDueDate());
        row.setCreateTime(createTime);

        NodeConfig node = findNode(task);
        row.setFlowDefKey(node == null ? null : node.procDefKey());
        if (node == null) {
            // 节点配置没找到（老版本流程）—— 从流程定义反查 flowKey
            row.setFlowDefKey(findFlowKey(task.getProcessDefinitionId()));
        }

        Map<String, Object> variables = instanceVariables(task.getProcessInstanceId());
        row.setBusinessKey(pickString(variables, BUSINESS_KEY_NAMES));
        row.setBusinessType(pickString(variables, BUSINESS_TYPE_NAMES));
        // 节点配置里带着 formKey / operations，一并存到任务上：列表和详情不用再解析 BPMN
        // variables 不在这里写 —— 任务被处理（审批提交）时才落快照
        row.setFormKey(node == null ? null : node.formKey());
        row.setOperations(node == null ? null : operationsJson(node));

        if (task.getAssignee() != null && !task.getAssignee().isBlank()) {
            // Flowable 的 assignee 就是用户的登录名
            row.setAssignee(task.getAssignee());
            row.setTaskStatus(BizTask.STATUS_PROCESSING);
            row.setClaimTime(createTime);
            // 处理人就是发起人 —— 留痕。策略（自动通过 / 标记 / 禁止）见
            // bpm.approval.same-assignee-policy，这里只如实记录
            row.setSameAsStarter(sameAssigneeHandler.shouldMark() && sameAssigneeHandler.isStarter(task) ? 1 : 0);
        } else {
            // 候选池模式：等人认领
            row.setTaskStatus(BizTask.STATUS_PENDING);
            row.setSameAsStarter(0);
        }

        BizTask existing = findByFlowTaskId(task.getId());
        if (existing == null) {
            bizTaskMapper.insert(row);
        } else {
            row.setId(existing.getId());
            bizTaskMapper.updateById(row);
        }
        writeCandidates(row, task, node);
        // 把任务身份挂到当前这一行 activity 上（轨迹里能直接看到谁认领的哪个任务）
        bizActivityWriter.linkTask(task.getProcessInstanceId(), task.getTaskDefinitionKey(), task.getExecutionId(),
                task.getId(), row.getId(), row.getAssignee());
    }

    /**
     * 任务被分配（认领）—— 候选池模式下有人认领时触发
     */
    public void onTaskAssigned(Task task) {
        BizTask row = findByFlowTaskId(task.getId());
        if (row == null) {
            // 认领事件可能比创建事件先到（极少）—— 补一条
            onTaskCreated(task);
            row = findByFlowTaskId(task.getId());
            if (row == null) {
                return;
            }
        }
        row.setAssignee(task.getAssignee());
        row.setTaskStatus(BizTask.STATUS_PROCESSING);
        row.setClaimTime(new Date());
        // 候选池里自己认领了自己的单，也要能查出来（不改变流转行为，只留痕）
        row.setSameAsStarter(sameAssigneeHandler.shouldMark() && sameAssigneeHandler.isStarter(task) ? 1 : 0);
        bizTaskMapper.updateById(row);
        bizActivityWriter.linkTask(task.getProcessInstanceId(), task.getTaskDefinitionKey(), task.getExecutionId(),
                task.getId(), row.getId(), task.getAssignee());
    }

    /**
     * 任务完成 —— 写状态、审批结果和备注
     *
     * @param eventVariables 完成事件带回来的变量（{@code complete()} 传进来的那批）
     */
    public void onTaskCompleted(Task task, Map<String, Object> eventVariables) {
        BizTask row = findByFlowTaskId(task.getId());
        if (row == null) {
            return;
        }
        Map<String, Object> variables = eventVariables != null && !eventVariables.isEmpty()
                ? eventVariables
                : instanceVariables(task.getProcessInstanceId());
        // action / comment 带节点前缀（{@code Activity_x_action}），老数据是裸名，两种都认
        String activityPrefix = VariablePrefixes.activityPrefix(task.getTaskDefinitionKey());
        String action = pickString(variables,
                activityPrefix == null ? VAR_ACTION : activityPrefix + VAR_ACTION, VAR_ACTION);
        String comment = pickString(variables,
                activityPrefix == null ? VAR_COMMENT : activityPrefix + VAR_COMMENT, VAR_COMMENT);

        row.setTaskStatus(statusOf(action));
        row.setApproveResult(action);
        row.setRemark(comment);
        row.setCompleteTime(new Date());
        // 任务被处理时才写变量快照 —— 就是这次提交的变量（事件没带时取实例当前变量）
        if (variables != null && !variables.isEmpty()) {
            row.setVariables(toJson(variables));
        }
        bizTaskMapper.updateById(row);
        // 实例变量镜像同步刷新（业务表就是变量的唯一来源，详情接口不再回查 Flowable）
        mergeInstanceVariables(task.getProcessInstanceId(), variables);
        // 轨迹上收尾这一行（按 task_id 精确落库：会签时同一节点多人并行，
        // 按 activityId 取「最近一行」会把结果写到别人身上）。action 同时记下来，
        // 时间线不用 join bpm_ru_task 就能显示「通过 / 驳回 / 退回 / 跳过」
        bizActivityWriter.finishTask(task.getId(), action);
    }

    /**
     * 任务被删（流程终止等）—— 还开着的标成撤销
     *
     * <p>正常完成的任务也会被删（{@code TASK_COMPLETED} 先于 {@code ENTITY_DELETED} 触发），
     * 所以这里只处理还开着的。
     */
    public void onTaskDeleted(Task task) {
        BizTask row = findByFlowTaskId(task.getId());
        if (row == null) {
            return;
        }
        Integer status = row.getTaskStatus();
        if (status != null && status != BizTask.STATUS_PENDING && status != BizTask.STATUS_PROCESSING) {
            return;
        }
        row.setTaskStatus(BizTask.STATUS_CANCELLED);
        row.setCompleteTime(new Date());
        bizTaskMapper.updateById(row);
    }

    /**
     * 把 Flowable 任务上的候选身份链接投影成这个任务的候选池。
     *
     * <p>候选来自任务的 identity link —— 这是 Flowable 运行时算出来的，比 XML 准：
     * 候选用户 / 候选组是表达式算出来的也会落在里面。
     *
     * <p>候选组的类型（职务 / 职级）和组织范围（公司 / 子公司 / 部门）Flowable 分不出来，
     * 从节点的 {@code extension_json} 里读：
     * <pre>
     * {"candidateGroupType": "position", "candidateGroupOrgType": "company"}
     * </pre>
     */
    private void writeCandidates(BizTask task, Task flowableTask, NodeConfig node) {
        // 重复写入时先清掉上一份候选（唯一键挡着，插重了会报错）
        candidateMapper.delete(new LambdaQueryWrapper<BizTaskCandidate>()
                .eq(BizTaskCandidate::getFlowTaskId, task.getFlowTaskId()));

        Map<String, Object> extension = node == null ? Map.of() : node.extension();
        String groupType = stringValue(extension.get(EXT_CANDIDATE_GROUP_TYPE));
        String orgType = stringValue(extension.get(EXT_CANDIDATE_GROUP_ORG_TYPE));
        OrgIds starterOrg = starterOrgIds(flowableTask.getProcessInstanceId());
        if ("dept".equalsIgnoreCase(orgType) && starterOrg.deptId() == null) {
            // 发起人没有 dept_id（人事数据缺失）：dept 范围圈不到人，任务只能靠指派 / 管理员处理
            log.warn("发起人无部门，dept 范围候选为空: instance={}", flowableTask.getProcessInstanceId());
        }
        if ("topDept".equalsIgnoreCase(orgType) && starterOrg.topDeptId() == null) {
            // 发起人的部门链上没有「部门」节点（直接挂在公司 / 子公司上）：顶级部门同样圈不到人
            log.warn("发起人无顶级部门，topDept 范围候选为空: instance={}",
                    flowableTask.getProcessInstanceId());
        }

        for (IdentityLinkInfo link : flowableTask.getIdentityLinks()) {
            if (!IdentityLinkType.CANDIDATE.equals(link.getType())) {
                continue;
            }
            if (link.getUserId() != null) {
                // 具体的人 —— 不涉及组织范围
                insertCandidate(task, BizTaskCandidate.TYPE_USER, link.getUserId(), null, null);
            } else if (link.getGroupId() != null) {
                // 候选组：position = 职务、level = 职级，其余（历史「候选角色」）按未知入库；
                // 组织范围取发起人所在的公司 / 子公司 / 顶级部门 / 当前部门
                int candidateType = BpmnNodeParser.candidateTypeOf(groupType);
                insertCandidate(task, candidateType, link.getGroupId(), orgType, starterOrg.idOf(orgType));
            }
        }
    }

    /**
     * 落一行候选。
     *
     * <p>职务 / 职级（以及历史「候选角色」留下的未知类型）把组织 id 拼进
     * {@code candidate_code}（{@code 组织id:编码}）：
     * 认领时后端拿用户自己的当前部门 / 顶级部门 / 公司各拼一份去 IN，组织范围不用再单独比对。
     * 候选用户（{@link BizTaskCandidate#TYPE_USER}）仍是裸登录名。
     */
    private void insertCandidate(BizTask task, Integer candidateType, String candidateCode,
                                 String orgType, Long orgId) {
        BizTaskCandidate candidate = new BizTaskCandidate();
        candidate.setBizTaskId(task.getId());
        candidate.setFlowTaskId(task.getFlowTaskId());
        candidate.setCandidateType(candidateType);
        candidate.setCandidateCode(withOrgPrefix(candidateType, candidateCode, orgId));
        candidate.setCandidateOrgType(orgType);
        candidate.setCandidateOrgId(orgId);
        candidateMapper.insert(candidate);
    }

    /**
     * 候选编码拼上组织 id —— 候选用户不加前缀，其余（职务 / 职级 / 历史未知类型）都拼。
     *
     * <p>组织 id 为空（发起人没有部门 / 顶级部门，或组织范围取不到值）时保留裸编码：
     * 这类候选永远匹配不上，只能靠指派或管理员处理。
     */
    private String withOrgPrefix(Integer candidateType, String candidateCode, Long orgId) {
        if (candidateType == null || candidateType == BizTaskCandidate.TYPE_USER) {
            return candidateCode;
        }
        return CandidateCodes.of(orgId, candidateCode);
    }

    /**
     * 发起人所在组织 —— 从流程实例镜像上取（发起流程时写好的快照）。
     *
     * <p>第一个任务创建时实例镜像还没落库（镜像是在流程启动之后才插的），
     * 这时当前用户就是发起人，直接用 token 里的。
     */
    private OrgIds starterOrgIds(String flowableInstanceId) {
        if (flowableInstanceId != null) {
            SysFlowInstance instance = instanceMapper.selectOne(new LambdaQueryWrapper<SysFlowInstance>()
                    .eq(SysFlowInstance::getFlowableInstanceId, flowableInstanceId)
                    .last("LIMIT 1"));
            if (instance != null) {
                return new OrgIds(instance.getStartCompanyId(),
                        instance.getStartSubsidiaryId() != null ? instance.getStartSubsidiaryId() : instance.getStartCompanyId(),
                        instance.getStartDeptId(),
                        instance.getStartTopDeptId());
            }
        }
        return new OrgIds(UserUtils.currentUserCompanyId(),
                UserUtils.currentUserSubsidiaryId() != null ? UserUtils.currentUserSubsidiaryId() : UserUtils.currentUserCompanyId(),
                UserUtils.currentUserDeptId(),
                UserUtils.currentUserTopDeptId());
    }

    /**
     * 找节点配置 —— 流程定义 id + 节点 key
     *
     * <p>顺带把节点上的自定义扩展属性带出来（候选组类型 / 组织范围在里面）。
     */
    private NodeConfig findNode(Task task) {
        BpmnProcessDefNode node = nodeMapper.selectOne(new LambdaQueryWrapper<BpmnProcessDefNode>()
                .eq(BpmnProcessDefNode::getProcDefId, task.getProcessDefinitionId())
                .eq(BpmnProcessDefNode::getNodeKey, task.getTaskDefinitionKey())
                .last("LIMIT 1"));
        if (node == null) {
            return null;
        }
        Map<String, Object> extension = parseExtension(node.getExtensionJson());
        return new NodeConfig(node.getId(), node.getProcDefKey(), node.getFormKey(),
                stringValue(extension.get(EXT_OPERATIONS)), extension);
    }

    /**
     * 解析节点的自定义扩展属性 JSON
     */
    private Map<String, Object> parseExtension(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed = objectMapper.readValue(json, Map.class);
            return parsed != null ? parsed : Map.of();
        } catch (Exception e) {
            log.warn("解析节点扩展属性失败: {}", json, e);
            return Map.of();
        }
    }

    private String stringValue(Object value) {
        return value instanceof String s ? s : null;
    }

    /**
     * 流程变量序列化成 JSON；没有变量时写 null（不占存储）
     */
    private String toJson(Map<String, Object> variables) {
        if (variables == null || variables.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(variables);
        } catch (Exception e) {
            log.warn("流程变量序列化失败", e);
            return null;
        }
    }

    /**
     * 操作配置列表序列化成 JSON；空列表写 null
     */
    private String toJson(List<?> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(values);
        } catch (Exception e) {
            log.warn("操作配置序列化失败", e);
            return null;
        }
    }

    /**
     * 节点允许的操作 —— 原始配置 JSON 数组（{@code operations} 是 JSON 列）
     *
     * <p>配置来自节点 {@code extensionElements} 里的 {@code flowable:operation} 元素：
     * <pre>
     * &lt;bpmn:extensionElements&gt;
     *   &lt;flowable:operation name="通过" code="pass" buttonType="primary" icon="CheckCircleOutlined"/&gt;
     *   &lt;flowable:operation name="拒绝" code="reject" buttonType="danger" icon="CloseCircleOutlined"/&gt;
     * &lt;/bpmn:extensionElements&gt;
     * </pre>
     *
     * <p>部署时 {@link BpmnNodeParser} 已经把整段扩展元素解析进
     * {@code bpm_process_def_node.extension_json} 的 {@code operation} 键，
     * 这里原样存下来（顺序即设计器里的顺序），名称 / 图标 / 样式都不做二次加工。
     *
     * <p>老版本流程没有扩展元素时，退回按 {@code flowable:operations} 的 code 串
     * 从 {@link OperationEnum} 目录展开。
     */
    private String operationsJson(NodeConfig node) {
        List<Object> configs = extensionOperations(node.extension());
        if (!configs.isEmpty()) {
            return toJson(configs);
        }
        return operationsFromCodes(node.operations());
    }

    /**
     * 从节点的扩展属性里取 operation 配置 —— 多个是 List，单个是 Map
     */
    private List<Object> extensionOperations(Map<String, Object> extension) {
        Object raw = extension == null ? null : extension.get(EXT_OPERATION);
        if (raw instanceof List<?> list) {
            return new ArrayList<>(list);
        }
        if (raw instanceof Map<?, ?>) {
            List<Object> single = new ArrayList<>(1);
            single.add(raw);
            return single;
        }
        return List.of();
    }

    /**
     * 兜底：只有 code 串时按操作目录展开成操作配置
     */
    private String operationsFromCodes(String commaSeparated) {
        if (commaSeparated == null || commaSeparated.isBlank()) {
            return null;
        }
        List<Operation> operations = new ArrayList<>();
        for (String raw : commaSeparated.split(",")) {
            String code = raw.trim();
            if (code.isEmpty()) {
                continue;
            }
            OperationEnum operation = OperationEnum.fromCode(code);
            if (operation == null) {
                log.warn("节点配置了未知的操作 code: {}", code);
                continue;
            }
            operations.add(operation.toDto());
        }
        if (operations.isEmpty()) {
            return null;
        }
        return toJson(operations);
    }

    /**
     * 节点没配置时，从流程版本反查业务 flowKey
     */
    private String findFlowKey(String processDefinitionId) {
        if (processDefinitionId == null) {
            return null;
        }
        FlowVersion version = versionMapper.selectOne(new LambdaQueryWrapper<FlowVersion>()
                .eq(FlowVersion::getFlowableProcessDefId, processDefinitionId)
                .last("LIMIT 1"));
        if (version == null) {
            return null;
        }
        FlowDefinition def = definitionMapper.selectById(version.getDefinitionId());
        return def == null ? null : def.getFlowKey();
    }

    /**
     * 审批动作 → 任务状态
     *
     * <p>{@code skip} 是候选池解析不到处理人时自动跳过节点写的动作
     * （见 {@link CandidateAssigneeResolver}），与「已通过」分开记，审计要能区分。
     */
    private int statusOf(String action) {
        if ("reject".equals(action)) {
            return BizTask.STATUS_REJECTED;
        }
        if (CandidateAssigneeResolver.SKIP_ACTION.equals(action)) {
            return BizTask.STATUS_SKIPPED;
        }
        return BizTask.STATUS_COMPLETED;
    }

    private BizTask findByFlowTaskId(String flowTaskId) {
        if (flowTaskId == null) {
            return null;
        }
        return bizTaskMapper.selectOne(new LambdaQueryWrapper<BizTask>()
                .eq(BizTask::getFlowTaskId, flowTaskId)
                .last("LIMIT 1"));
    }

    /**
     * 取流程实例上的变量 —— 业务单据 key / 业务类型 / 审批结果从这儿来
     *
     * <p>读业务镜像表 {@code bpm_ru_flow_instance.variables}，不回查 Flowable：
     * 实例一结束运行变量就没了，历史变量又受历史等级限制。
     */
    private Map<String, Object> instanceVariables(String processInstanceId) {
        SysFlowInstance instance = findInstance(processInstanceId);
        return instance == null ? Map.of() : parseVariables(instance.getVariables());
    }

    /**
     * 把这次提交的变量合并进实例镜像（{@code bpm_ru_flow_instance.variables}）
     *
     * <p>任务提交的变量在 Flowable 里就是流程变量，这里同步覆盖到镜像上，
     * 后续节点、待办详情、流程详情都直接读镜像。
     */
    private void mergeInstanceVariables(String processInstanceId, Map<String, Object> submitted) {
        if (processInstanceId == null || submitted == null || submitted.isEmpty()) {
            return;
        }
        SysFlowInstance instance = findInstance(processInstanceId);
        if (instance == null) {
            return;
        }
        Map<String, Object> merged = new HashMap<>(parseVariables(instance.getVariables()));
        merged.putAll(submitted);
        try {
            // 只更新 variables 一列，别把状态、结束时间等并发改动覆盖掉
            instanceMapper.update(null, new LambdaUpdateWrapper<SysFlowInstance>()
                    .eq(SysFlowInstance::getId, instance.getId())
                    .set(SysFlowInstance::getVariables, objectMapper.writeValueAsString(merged)));
        } catch (Exception e) {
            log.warn("刷新实例变量快照失败: instance={}", processInstanceId, e);
        }
    }

    private SysFlowInstance findInstance(String flowableInstanceId) {
        if (flowableInstanceId == null) {
            return null;
        }
        return instanceMapper.selectOne(new LambdaQueryWrapper<SysFlowInstance>()
                .eq(SysFlowInstance::getFlowableInstanceId, flowableInstanceId)
                .last("LIMIT 1"));
    }

    /**
     * 实例变量快照 JSON → Map
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> parseVariables(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed = objectMapper.readValue(json, Map.class);
            return parsed != null ? parsed : Map.of();
        } catch (Exception e) {
            log.warn("解析实例变量快照失败", e);
            return Map.of();
        }
    }

    /**
     * 从流程变量里取第一个能取到的字符串值
     */
    private String pickString(Map<String, Object> variables, String... names) {
        if (variables == null) {
            return null;
        }
        for (String name : names) {
            Object value = variables.get(name);
            if (value != null && !value.toString().isBlank()) {
                return value.toString();
            }
        }
        return null;
    }

    /**
     * 节点配置
     *
     * @param nodeId     {@code bpm_process_def_node.id}
     * @param procDefKey 业务 flowKey
     * @param formKey    节点表单标识（{@code bpm_process_def_node.form_key}）
     * @param operations 节点允许的操作，逗号分隔
     * @param extension  节点上的自定义扩展属性（候选组类型 / 组织范围在里面）
     */
    private record NodeConfig(Long nodeId, String procDefKey, String formKey, String operations,
                              Map<String, Object> extension) {
    }

    /**
     * 发起人所在的公司 / 子公司 / 顶级部门 / 当前部门
     *
     * @param orgType company 公司 / subsidiary 子公司 / topDept 顶级部门 / dept 当前部门；其它按公司算
     */
    private record OrgIds(Long companyId, Long subsidiaryId, Long deptId, Long topDeptId) {

        Long idOf(String orgType) {
            if ("subsidiary".equalsIgnoreCase(orgType)) {
                return subsidiaryId;
            }
            if ("topDept".equalsIgnoreCase(orgType)) {
                return topDeptId;
            }
            if ("dept".equalsIgnoreCase(orgType)) {
                return deptId;
            }
            return companyId;
        }
    }
}
