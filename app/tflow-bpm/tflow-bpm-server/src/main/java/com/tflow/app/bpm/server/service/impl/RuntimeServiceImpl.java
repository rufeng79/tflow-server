package com.tflow.app.bpm.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.sys.api.dto.UserInfo;
import com.tflow.app.sys.api.feign.UserFeignClient;
import com.tflow.app.bpm.server.config.SameAssigneePolicy;
import com.tflow.app.bpm.server.dto.ApprovalParams;
import com.tflow.app.bpm.server.dto.ApprovalResult;
import com.tflow.app.bpm.server.dto.ClaimResult;
import com.tflow.app.bpm.server.dto.CurrentTaskResponse;
import com.tflow.app.bpm.server.dto.FlowVersionResponse;
import com.tflow.app.bpm.server.dto.InstanceListQuery;
import com.tflow.app.bpm.server.dto.InstanceTaskState;
import com.tflow.app.bpm.server.dto.NodeHistoryItem;
import com.tflow.app.bpm.server.dto.Operation;
import com.tflow.app.bpm.server.dto.OperationEnum;
import com.tflow.app.bpm.server.dto.ProcessActivityData;
import com.tflow.app.bpm.server.dto.ProcessAttachmentData;
import com.tflow.app.bpm.server.dto.ProcessAttachments;
import com.tflow.app.bpm.server.dto.ProcessCurrentTask;
import com.tflow.app.bpm.server.dto.ProcessData;
import com.tflow.app.bpm.server.dto.ProcessDiagram;
import com.tflow.app.bpm.server.dto.ProcessDiagramData;
import com.tflow.app.bpm.server.dto.ProcessFormData;
import com.tflow.app.bpm.server.dto.ProcessInstance;
import com.tflow.app.bpm.server.dto.ProcessInstanceDetail;
import com.tflow.app.bpm.server.dto.ProcessInstanceItem;
import com.tflow.app.bpm.server.dto.ProcessInstanceStatus;
import com.tflow.app.bpm.server.dto.ProcessNodeData;
import com.tflow.app.bpm.server.dto.ProcessNodeTrace;
import com.tflow.app.bpm.server.dto.ProcessTaskLog;
import com.tflow.app.bpm.server.dto.ReturnTargetData;
import com.tflow.app.bpm.server.dto.StartFormResponse;
import com.tflow.app.bpm.server.dto.StartProcessParams;
import com.tflow.app.bpm.server.dto.StartableProcess;
import com.tflow.app.bpm.server.dto.TaskItem;
import com.tflow.app.bpm.server.entity.BizActivity;
import com.tflow.app.bpm.server.entity.BizTask;
import com.tflow.app.bpm.server.entity.BizTaskCandidate;
import com.tflow.app.bpm.server.entity.BizTaskLog;
import com.tflow.app.bpm.server.entity.BpmnProcessDefNode;
import com.tflow.app.bpm.server.entity.FlowDefinition;
import com.tflow.app.bpm.server.entity.FlowVersion;
import com.tflow.app.bpm.server.entity.SysFile;
import com.tflow.app.bpm.server.entity.SysFlowInstance;
import com.tflow.app.bpm.server.entity.SysForm;
import com.tflow.app.bpm.server.mapper.sharding.BizActivityMapper;
import com.tflow.app.bpm.server.mapper.sharding.BizTaskCandidateMapper;
import com.tflow.app.bpm.server.mapper.sharding.BizTaskLogMapper;
import com.tflow.app.bpm.server.mapper.sharding.BizTaskMapper;
import com.tflow.app.bpm.server.mapper.normal.BpmnProcessDefNodeMapper;
import com.tflow.app.bpm.server.mapper.normal.FlowDefinitionMapper;
import com.tflow.app.bpm.server.mapper.normal.FlowVersionMapper;
import com.tflow.app.bpm.server.mapper.sharding.SysFlowInstanceMapper;
import com.tflow.app.bpm.server.mapper.normal.SysFormMapper;
import com.tflow.app.bpm.server.service.FileService;
import com.tflow.app.bpm.server.service.FlowAuthService;
import com.tflow.app.bpm.server.service.FlowDefinitionService;
import com.tflow.app.bpm.server.service.FlowVersionService;
import com.tflow.app.bpm.server.service.RuntimeService;
import com.tflow.app.bpm.server.service.SysFormService;
import com.tflow.app.bpm.server.support.BpmnNodeParser;
import com.tflow.app.bpm.server.support.CandidateCodes;
import com.tflow.app.bpm.server.support.SameAssigneeHandler;
import com.tflow.app.bpm.server.support.VariablePrefixes;
import com.tflow.app.bpm.server.support.archive.ArchiveTimes;
import com.tflow.function.common.context.TenantContextHolder;
import com.tflow.function.common.security.RoleScope;
import com.tflow.function.common.security.UserUtils;
import com.tflow.function.common.security.entity.AuthUser;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.web.exception.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.IdentityService;
import org.flowable.engine.TaskService;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.Task;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Arrays;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class RuntimeServiceImpl
        extends ServiceImpl<FlowDefinitionMapper, FlowDefinition>
        implements RuntimeService {

    private final FlowDefinitionService definitionService;
    private final FlowVersionService versionService;
    private final SysFormService formService;
    private final FlowAuthService flowAuthService;
    private final FlowVersionMapper versionMapper;
    private final SysFormMapper formMapper;
    private final SysFlowInstanceMapper instanceMapper;
    private final BizTaskMapper bizTaskMapper;
    private final BizTaskCandidateMapper candidateMapper;
    private final BizTaskLogMapper taskLogMapper;
    private final BizActivityMapper bizActivityMapper;
    private final BpmnProcessDefNodeMapper nodeMapper;

    /**
     * 审批附件：提交时把临时附件绑到任务上
     */
    private final FileService fileService;

    /**
     * Flowable 的运行时服务 —— <b>只用来启动流程</b>（写操作），不在这里查任何东西。
     *
     * <p>查询一律走业务表（{@code bpm_ru_task} / {@code bpm_ru_activity} / {@code bpm_ru_flow_instance} /
     * {@code bpm_process_def_node}），不回查 Flowable 的运行时 / 历史表。
     */
    private final org.flowable.engine.RuntimeService flowableRuntimeService;
    private final TaskService taskService;
    private final IdentityService identityService;

    private final UserFeignClient userFeignClient;

    /**
     * 申请人与处理人相同时的处理（策略见 {@code bpm.approval.same-assignee-policy}）
     */
    private final SameAssigneeHandler sameAssigneeHandler;

    private final ObjectMapper objectMapper;

    /**
     * 取不到 BPMN 开始事件时的占位节点 id（和历史 timelines 里的 key 一致）
     */
    private static final String NODE_START_ID = "__start__";

    /**
     * 流程查询允许的状态值 —— 与 {@link #resolveInstanceStatus} 的输出一一对应
     */
    private static final Set<String> QUERY_STATUSES =
            Set.of("running", "completed", "rejected", "cancelled");

    /**
     * 「进行中」的状态值 —— 它决定查热表还是历史表，代码里要按值比较
     */
    private static final String STATUS_RUNNING = "running";

    /**
     * 已结束的流程最远能查多久 —— 历史表里是全量数据，不限时间等于全表扫
     */
    private static final int QUERY_END_TIME_MONTHS = 2;

    /**
     * 节点上的「可执行操作」属性名（{@code flowable:operations="pass,reject"}）
     *
     * <p>老流程没写 {@code <flowable:operation/>} 扩展元素时用它兜底。
     */
    private static final String EXT_OPERATIONS_ATTR = "operations";

    /**
     * 业务单据 key 在流程变量里的可能名字（与 BizTaskWriter / BizActivityWriter 的约定一致）
     */
    private static final String[] BUSINESS_KEY_NAMES = {"businessKey", "business_key", "bizKey"};

    /**
     * 业务类型在流程变量里的可能名字
     */
    private static final String[] BUSINESS_TYPE_NAMES = {"businessType", "business_type", "bizType"};

    /**
     * 审批动作 / 意见变量名（加节点前缀前）
     */
    private static final String VAR_ACTION = "action";
    private static final String VAR_COMMENT = "comment";

    // ==================== §13.1 listStartable ====================

    @Override
    public PageResponse<StartableProcess> listStartable(String flowKey, String name, String category,
                                                        long page, long size) {
        Page<FlowDefinition> mpPage = new Page<>(page, size);

        LambdaQueryWrapper<FlowDefinition> defWrapper = new LambdaQueryWrapper<>();
        defWrapper.isNotNull(FlowDefinition::getLatestVersion);
        if (flowKey != null && !flowKey.isEmpty()) {
            defWrapper.like(FlowDefinition::getFlowKey, flowKey);
        }
        if (name != null && !name.isEmpty()) {
            defWrapper.like(FlowDefinition::getName, name);
        }
        if (category != null && !category.isEmpty()) {
            defWrapper.eq(FlowDefinition::getCategory, category);
        }
        // 授权过滤：只留下「没配授权」或「授权名单命中当前岗位 / 当前用户」的流程。
        // 拼在查询上而不是查完再过滤，分页的 total 才对。
        AuthUser me = UserUtils.currentUser();
        flowAuthService.applyStartableFilter(defWrapper,
                me == null ? null : me.getCurrentPostId(),
                me == null ? null : me.getUserId());
        defWrapper.orderByDesc(FlowDefinition::getCreateTime);

        Page<FlowDefinition> result = baseMapper.selectPage(mpPage, defWrapper);

        List<StartableProcess> items = new ArrayList<>();
        for (FlowDefinition def : result.getRecords()) {
            FlowVersion v = versionMapper.selectOne(new LambdaQueryWrapper<FlowVersion>()
                    .eq(FlowVersion::getDefinitionId, def.getId())
                    .eq(FlowVersion::getVersion, def.getLatestVersion()));
            if (v == null) {
                continue;
            }
            StartableProcess sp = new StartableProcess();
            sp.setId(def.getId());
            sp.setFlowKey(def.getFlowKey());
            sp.setName(def.getName());
            sp.setCategory(def.getCategory());
            sp.setDescription(def.getDescription());
            sp.setDeployedVersionId(v.getId());
            sp.setDeployedVersionName("v" + v.getVersion());
            items.add(sp);
        }
        return new PageResponse<>(items, (int) page, (int) size, (int) result.getTotal());
    }

    // ==================== §13.9 listInstances ====================

    @Override
    public PageResponse<ProcessInstanceItem> listInstances(Long flowDefinitionId, String processInstanceId,
                                                           String startByName, String assigneeName,
                                                           List<String> status,
                                                           Date startTimeStart, Date startTimeEnd,
                                                           Date endTimeStart, Date endTimeEnd,
                                                           String source, long page, long size) {
        // 状态必选；「进行中」与其它互斥（互斥了才能一句话决定查哪张表）
        List<String> statuses = normalizeStatuses(status);

        InstanceListQuery query = new InstanceListQuery();
        query.setFlowDefinitionId(flowDefinitionId);
        if (processInstanceId != null && !processInstanceId.isBlank()) {
            // 库里存的是不带前缀的 UUID，用户可能连 PROC- 一起搜
            String instanceKeyword = stripPrefixQuietly(processInstanceId.trim());
            if (!instanceKeyword.isBlank()) {
                query.setInstanceKeyword(instanceKeyword);
            }
        }
        if (startByName != null && !startByName.isBlank()) {
            query.setStartByName(startByName.trim());
        }
        if (assigneeName != null && !assigneeName.isBlank()) {
            query.setAssigneeName(assigneeName.trim());
        }
        applyStatusFilter(query, statuses);
        query.setStartTimeFrom(startTimeStart);
        query.setStartTimeTo(startTimeEnd);

        // 已结束的流程必须带结束时间：历史表里存着全部历史数据，不圈时间就是全表扫。
        // 只查「进行中」时忽略结束时间 —— 进行中的实例 end_time 本来就为空，
        // 带上它只会把结果筛成空，属于用户的误操作。
        boolean runningOnly = statuses.size() == 1 && statuses.contains(STATUS_RUNNING);
        if (!runningOnly) {
            applyEndTimeWindow(query, endTimeStart, endTimeEnd);
        }

        // 数据权限：按「发起人部门」收窄（@DataPerm 标在 selectPermittedPage 上）。
        // 这里只影响流程查询列表，详情 / 审批等内部按实例 id 的查询不走这条路。
        //
        // 查哪张表看状态：进行中查热表，已结束的查历史表（流程一结束就复制过去了）。
        query.setQueryHistory(resolveHistoryQuery(source, statuses));
        Page<SysFlowInstance> result = query.isQueryHistory()
                ? instanceMapper.selectPermittedPageHis(new Page<>(page, size), query)
                : instanceMapper.selectPermittedPage(new Page<>(page, size), query);
        List<SysFlowInstance> records = result.getRecords();
        if (records.isEmpty()) {
            return new PageResponse<>(new ArrayList<>(), (int) page, (int) size, (int) result.getTotal());
        }

        // 流程定义一次性批量取 —— 列表里要展示流程名 / flowKey，逐行查会 N+1
        Set<Long> defIds = records.stream()
                .map(SysFlowInstance::getFlowDefinitionId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, FlowDefinition> defMap = new HashMap<>();
        if (!defIds.isEmpty()) {
            for (FlowDefinition def : baseMapper.selectBatchIds(defIds)) {
                defMap.put(def.getId(), def);
            }
        }

        // 当前任务也一次性取；并行 / 会签时一个实例可能有多条
        List<String> instanceIds = records.stream()
                .map(SysFlowInstance::getFlowableInstanceId)
                .filter(Objects::nonNull)
                .toList();
        Map<String, List<BizTask>> activeMap = new HashMap<>();
        if (!instanceIds.isEmpty()) {
            List<BizTask> activeTasks = bizTaskMapper.selectList(new LambdaQueryWrapper<BizTask>()
                    .in(BizTask::getFlowProcInstId, instanceIds)
                    .in(BizTask::getTaskStatus, List.of(BizTask.STATUS_PENDING, BizTask.STATUS_PROCESSING))
                    .orderByDesc(BizTask::getCreateTime));
            for (BizTask task : activeTasks) {
                activeMap.computeIfAbsent(task.getFlowProcInstId(), key -> new ArrayList<>()).add(task);
            }
        }

        List<ProcessInstanceItem> items = new ArrayList<>();
        for (SysFlowInstance inst : records) {
            FlowDefinition def = defMap.get(inst.getFlowDefinitionId());
            List<BizTask> tasks = activeMap.getOrDefault(inst.getFlowableInstanceId(), List.of());

            ProcessInstanceItem item = new ProcessInstanceItem();
            item.setId("PROC-" + inst.getFlowableInstanceId());
            item.setFlowDefinitionId(inst.getFlowDefinitionId());
            item.setFlowVersionId(inst.getFlowVersionId());
            item.setFlowKey(def != null ? def.getFlowKey() : null);
            item.setFlowDefinitionName(def != null ? def.getName() : null);
            item.setStartBy(inst.getStartBy());
            item.setStartByName(inst.getStartByName());
            item.setStartTime(inst.getStartTime());
            item.setEndTime(inst.getEndTime());
            item.setStatus(resolveInstanceStatus(inst));
            if (!tasks.isEmpty()) {
                item.setCurrentTaskName(joinTaskNames(tasks));
                item.setCurrentAssigneeName(joinTaskAssignees(tasks));
            }
            items.add(item);
        }
        return new PageResponse<>(items, (int) page, (int) size, (int) result.getTotal());
    }

    /**
     * 决定这次查热表还是历史表。
     *
     * <p>流程结束时会立刻把实例复制进 {@code bpm_his_flow_instance}（见
     * {@code FlowFinishArchiveListener}），所以：
     * <ul>
     *   <li>查「进行中」—— 还在跑的数据只在热表里，查 {@code bpm_ru_flow_instance}；</li>
     *   <li>查已结束的状态 —— 历史表里一定有，查 {@code bpm_his_flow_instance}。</li>
     * </ul>
     *
     * <p>{@code source} 是留给运维排查的显式开关（{@code hot} / {@code his}），
     * 正常查询不用传。
     */
    static boolean resolveHistoryQuery(String source, List<String> statuses) {
        if ("his".equalsIgnoreCase(source)) {
            return true;
        }
        if ("hot".equalsIgnoreCase(source)) {
            return false;
        }
        return !statuses.contains(STATUS_RUNNING);
    }

    /**
     * 状态多选 → 四个开关。
     *
     * <p>「进行中」与其它三个互斥，所以这里最多亮三个；条件怎么落成 SQL 见
     * {@code mapper/SysFlowInstanceMapper.xml}。
     */
    static void applyStatusFilter(InstanceListQuery query, List<String> statuses) {
        query.setStatusFiltered(true);
        for (String status : statuses) {
            switch (status) {
                case STATUS_RUNNING -> query.setIncludeRunning(true);
                case "completed" -> query.setIncludeCompleted(true);
                case "rejected" -> query.setIncludeRejected(true);
                case "cancelled" -> query.setIncludeCancelled(true);
                default -> {
                    // normalizeStatuses 已经拦掉了非法值，走到这里只能是新加的状态没在这里处理
                }
            }
        }
    }

    /**
     * 结束时间窗口：查已结束的流程必传，且只能查最近两个月。
     *
     * <p>上限不限 —— 传一个未来时间只会让结果为空，不值得为此报错。
     */
    private void applyEndTimeWindow(InstanceListQuery query, Date endTimeStart, Date endTimeEnd) {
        validateEndTimeWindow(endTimeStart, endTimeEnd);
        query.setEndTimeFrom(endTimeStart);
        query.setEndTimeTo(endTimeEnd);
    }

    static void validateEndTimeWindow(Date endTimeStart, Date endTimeEnd) {
        if (endTimeStart == null || endTimeEnd == null) {
            throw new BizException("TASK-400", "bpm.error.end.time.required");
        }
        LocalDateTime from = ArchiveTimes.toLocalDateTime(endTimeStart);
        LocalDateTime to = ArchiveTimes.toLocalDateTime(endTimeEnd);
        if (to.isBefore(from)) {
            throw new BizException("TASK-400", "bpm.error.end.time.range.invalid");
        }
        LocalDateTime floor = LocalDate.now().minusMonths(QUERY_END_TIME_MONTHS).atStartOfDay();
        if (from.isBefore(floor)) {
            throw new BizException("TASK-400",
                    "结束时间只能查最近 " + QUERY_END_TIME_MONTHS + " 个月（不早于 "
                            + ArchiveTimes.DISPLAY.format(floor) + "）");
        }
    }

    /**
     * 校验并规整状态参数：必选、只认四个值、进行中不能和别的混着传。
     *
     * <p>兼容 {@code status=running,completed} 这种逗号串（Spring 一般会自己拆成数组，
     * 但直接拼在 URL 里的调用方不一定会重复 key）。
     */
    static List<String> normalizeStatuses(List<String> status) {
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        if (status != null) {
            for (String raw : status) {
                if (raw == null) {
                    continue;
                }
                for (String part : raw.split(",")) {
                    String value = part.trim().toLowerCase(Locale.ROOT);
                    if (value.isEmpty()) {
                        continue;
                    }
                    if (!QUERY_STATUSES.contains(value)) {
                        throw new BizException("TASK-400", "不认识的流程状态：" + part.trim());
                    }
                    normalized.add(value);
                }
            }
        }
        if (normalized.isEmpty()) {
            throw new BizException("TASK-400", "bpm.error.status.select.required");
        }
        if (normalized.contains(STATUS_RUNNING) && normalized.size() > 1) {
            throw new BizException("TASK-400", "bpm.error.running.status.exclusive");
        }
        return new ArrayList<>(normalized);
    }

    /**
     * 查询参数里的实例 id：「PROC-xxx」→「xxx」；裸 id 原样返回（不抛异常）
     */
    private String stripPrefixQuietly(String instanceRef) {
        String s = instanceRef;
        if (s.regionMatches(true, 0, "PROC-", 0, "PROC-".length())) {
            s = s.substring("PROC-".length());
        }
        return s;
    }

    private FlowVersion findLatestDeployedVersion(Long definitionId) {
        LambdaQueryWrapper<FlowVersion> w = new LambdaQueryWrapper<>();
        w.eq(FlowVersion::getDefinitionId, definitionId)
                .eq(FlowVersion::getStatus, 1)
                .orderByDesc(FlowVersion::getVersion)
                .last("LIMIT 1");
        return versionMapper.selectOne(w);
    }

    // ==================== §13.2 getStartForm ====================

    @Override
    public StartFormResponse getStartForm(String flowKey) {
        FlowDefinition def = baseMapper.selectOne(
                new LambdaQueryWrapper<FlowDefinition>().eq(FlowDefinition::getFlowKey, flowKey));
        if (def == null) {
            throw new BizException("runtime.process.notfound");
        }
        FlowVersion version = findLatestDeployedVersion(def.getId());
        if (version == null) {
            throw new BizException("runtime.process.notfound");
        }

        // 启动表单 = 已部署版本配置的初始表单（§11.16 可改）
        SysForm form = resolveStartForm(def, version);

        StartFormResponse resp = new StartFormResponse();
        resp.setFlowDefinitionId(def.getId());
        resp.setFlowVersionId(version.getId());
        resp.setFormName(form != null ? form.getName() : null);
        resp.setFormId(form != null ? form.getId() : null);
        resp.setFlowName(def.getName());
        resp.setCategory(def.getCategory());
        resp.setVersionName("v" + version.getVersion());
        resp.setFormSchema(form != null ? form.getFormSchema() : null);
        return resp;
    }

    // ==================== §13.3 startProcess ====================

    @Override
    @Transactional
    public ProcessInstance startProcess(StartProcessParams params) {
        FlowDefinition def = definitionService.getDefinition(params.getFlowDefinitionId());
        FlowVersionResponse version = versionService.getVersion(params.getFlowVersionId());

        // 授权校验必须在引擎启动之前 —— 列表过滤只是「看不到」，这里才是「发不了」
        AuthUser currentUser = UserUtils.currentUser();
        if (currentUser != null && !flowAuthService.canStart(def.getId(),
                currentUser.getCurrentPostId(), currentUser.getUserId())) {
            throw new BizException("FLOW-403", "bpm.error.start.permission.denied", 1);
        }

        if (params.getFormId() != null) {
            SysForm form = formService.getForm(params.getFormId());
            if (!form.getFlowId().equals(def.getId()) || !form.getVersionId().equals(version.getId())) {
                throw new BizException("validation.flow.notfound");
            }
        }
        if (version.getStatus() == null || version.getStatus() != 1 || version.getFlowableProcessDefId() == null) {
            throw new BizException("runtime.process.notfound");
        }

        // 业务请求链路 SecurityContextHolder 已有 AuthUser principal，
        // 由 FeignConfig.requestInterceptor 自动识别并填 X-User-Context 头。
        UserInfo starter = userFeignClient.getById(UserUtils.currentUserId());
        if (starter == null) {
            throw new BizException("runtime.process.noapplicant");
        }

        // 发起表单变量统一加 start_ 前缀（businessKey / applyUserId 等系统键不加），
        // 这样后续节点提交的同名字段不会覆盖发起时的值
        Map<String, Object> vars = VariablePrefixes.prefixForStart(params.getVariables());

        vars.put("applyUserId", starter.getId());

        // 发起备注：按发起变量的规则加前缀（start_remark），
        // 这样读发起节点变量时能原样还原成 remark，节点内也能用 ${start_remark} 引用
        if (params.getRemark() != null && !params.getRemark().isBlank()) {
            vars.put(VariablePrefixes.START_PREFIX + "remark", params.getRemark().trim());
        }

        identityService.setAuthenticatedUserId(starter.getUsername());
        org.flowable.engine.runtime.ProcessInstance pi;
        try {
            pi = flowableRuntimeService.startProcessInstanceById(
                    version.getFlowableProcessDefId(), vars);
        } finally {
            identityService.setAuthenticatedUserId(null);
        }

        // write-through：镜像流程实例
        SysFlowInstance mirror = new SysFlowInstance();
        mirror.setFlowableInstanceId(pi.getId());
        mirror.setFlowDefinitionId(def.getId());
        mirror.setFlowVersionId(version.getId());
        mirror.setStartBy(starter.getId());
        mirror.setStartByName(starter.getUsername());
        // 发起人所在的公司 / 子公司 / 部门 / 顶级部门 —— 候选池按「发起人所在」圈人时用，
        // 流程查询的数据权限也拿 start_dept_id 做部门过滤。
        // 取 token 里的值（= 当前岗位所在部门）：用户表上的 dept_id 是老冗余列，
        // 换过岗位之后可能和当前岗位对不上；取不到再退回 UserInfo。
        mirror.setStartCompanyId(currentUser != null && currentUser.getCompanyId() != null
                ? currentUser.getCompanyId() : starter.getCompanyId());
        mirror.setStartSubsidiaryId(currentUser != null && currentUser.getSubsidiaryId() != null
                ? currentUser.getSubsidiaryId() : starter.getSubsidiaryId());
        mirror.setStartDeptId(currentUser != null && currentUser.getDeptId() != null
                ? currentUser.getDeptId() : starter.getDeptId());
        // 顶级部门只在 token 里（登录时算好），UserInfo 上没有这一列
        mirror.setStartTopDeptId(UserUtils.currentUserTopDeptId());
        mirror.setStartTime(pi.getStartTime() != null ? pi.getStartTime() : new Date());
        mirror.setStatus(SysFlowInstance.STATUS_RUNNING);
        // 发起时提交的变量整份存到镜像上 —— 之后待办 / 详情都读这一列
        mirror.setVariables(toVariablesJson(vars));
        // 发起节点的附件 id 也落在镜像上；对象归属在 insert 之后再绑（要用到自增 id）。
        // 附件总数同步写初值（只算发起时「添加附件」传的，不含表单 Upload 字段的 extAttachmentIds）
        List<Long> startAttachmentIds = normalizeIds(params.getAttachmentIds());
        mirror.setStartAttachmentIds(toIdsJson(startAttachmentIds));
        mirror.setAttachmentCount(startAttachmentIds.size());
        instanceMapper.insert(mirror);

        // 附件绑定与发起同事务：绑不上（被别人用了 / 不存在）整个发起回滚
        fileService.bindToInstance(params.getAttachmentIds(), mirror.getId());

        // 表单里 Upload 字段上传的文件（extAttachmentIds）：和上面一样绑到实例，
        // 只是不写 start_attachment_ids —— 表单里的附件属于表单本身，不进「附件」页，
        // 也不计入 attachment_count。
        // 不绑的话它们会被临时附件清理任务删掉。
        fileService.bindToInstance(params.getExtAttachmentIds(), mirror.getId());

        // 引擎是边启动边派发事件的：首个节点的 ACTIVITY_STARTED / TASK_CREATED 早于上面这次插入，
        // 那时读不到变量，business_key / business_type 是空的 —— 镜像写好之后补一次
        backfillBusinessKey(pi.getId(), vars);

        // 首个节点就是发起人本人时按策略处理（默认自动通过并留痕）——
        // 由 TASK_CREATED 事件在 BizTaskEventListener 里触发，此时已经跑完了；
        // 整条流程都是同一个人的极端情况会直接走完，镜像状态要跟着对齐。
        syncInstanceIfFinished(mirror);

        ProcessInstance resp = new ProcessInstance();
        resp.setId("PROC-" + pi.getId());
        resp.setFlowDefinitionId(def.getId());
        resp.setFlowVersionId(version.getId());
        resp.setStartBy(starter.getId());
        resp.setStartByName(starter.getUsername());
        resp.setStartTime(pi.getStartTime() != null ? pi.getStartTime() : new Date());
        resp.setStatus("running");
        resp.setCurrentTaskName(null);
        return resp;
    }

    /**
     * 全部任务都处理完了，把实例镜像同步成已完成。
     *
     * <p>正常审批的收尾在 {@link #approve} 里（{@code next == null} 分支）做，
     * 但「发起即结束」（首个节点就是发起人本人、被自动通过）走不到那一步，得单独对齐，
     * 否则列表里会一直显示「进行中」。
     *
     * <p>只读 {@code bpm_ru_task}，不回查 Flowable：一个 userTask 都没有的流程（
     * 开始 → 服务任务 → 结束）业务表判断不了，保持「进行中」，不在业务侧猜。
     */
    private void syncInstanceIfFinished(SysFlowInstance inst) {
        if (inst == null || inst.getStatus() == null
                || inst.getStatus() != SysFlowInstance.STATUS_RUNNING) {
            return;
        }
        if (countTasks(inst.getFlowableInstanceId(), true) > 0) {
            return;
        }
        if (countTasks(inst.getFlowableInstanceId(), false) == 0) {
            log.debug("实例没有任何业务任务，不按 bpm_ru_task 判结束: instance={}", inst.getFlowableInstanceId());
            return;
        }
        instanceMapper.update(null, new LambdaUpdateWrapper<SysFlowInstance>()
                .eq(SysFlowInstance::getId, inst.getId())
                .set(SysFlowInstance::getStatus, SysFlowInstance.STATUS_FINISHED)
                .set(SysFlowInstance::getResult, "pass")
                .set(SysFlowInstance::getEndTime, new Date()));
    }

    /**
     * 实例上的任务数（{@code activeOnly} = 只数还开着的：待认领 + 处理中）
     */
    private long countTasks(String flowableInstanceId, boolean activeOnly) {
        if (flowableInstanceId == null) {
            return 0;
        }
        LambdaQueryWrapper<BizTask> wrapper = new LambdaQueryWrapper<BizTask>()
                .eq(BizTask::getFlowProcInstId, flowableInstanceId);
        if (activeOnly) {
            wrapper.in(BizTask::getTaskStatus, List.of(BizTask.STATUS_PENDING, BizTask.STATUS_PROCESSING));
        }
        Long count = bizTaskMapper.selectCount(wrapper);
        return count == null ? 0 : count;
    }

    // ==================== §13.4 listTasks ====================

    @Override
    public PageResponse<TaskItem> listTasks(String type, String category, String keyword,
                                            long page, long size) {
        if (type == null || type.isEmpty()) {
            throw new BizException("runtime.tasks.type.invalid");
        }
        String username = UserUtils.currentUsername();
        TaskListFilter filter = resolveTaskListFilter(baseMapper, category, keyword);

        switch (type) {
            case "todo":
                return listTodoTasks(username, page, size, filter);
            case "started":
                return listStartedTasks(username, page, size, filter);
            case "unassigned":
                return listUnassignedTasks(username, page, size, filter);
            default:
                throw new BizException("runtime.tasks.type.invalid");
        }
    }

    /**
     * 解析任务列表的筛选条件；category 与 keyword 都为空时返回 {@code null}，表示不加任何过滤。
     *
     * <p>category 精确匹配流程分类，走 {@code bpm_flow_definition.category}，命中定义 id 后按 AND 收窄。
     * keyword 同时模糊匹配流程名称和发起人姓名，二者取并集：流程名不是实例表上的列，先到
     * {@code bpm_flow_definition} 查一次拿到命中的 definition id；发起人姓名直接走实例表的快照列。
     * 一次额外查询换掉逐行回查，也保证分页 total 正确。
     */
    static TaskListFilter resolveTaskListFilter(FlowDefinitionMapper mapper,
                                                String category, String keyword) {
        String categoryValue = trimToNull(category);
        String keywordValue = trimToNull(keyword);
        if (categoryValue == null && keywordValue == null) {
            return null;
        }

        // category 精确、keyword 模糊，是两条独立的路径：category 的结果要按 AND 收窄，
        // keyword 的流程名结果要跟发起人姓名按 OR 合并，不能混成一条 AND 查询。
        Set<Long> categoryDefinitionIds = null;
        if (categoryValue != null) {
            categoryDefinitionIds = mapper.selectList(new LambdaQueryWrapper<FlowDefinition>()
                            .select(FlowDefinition::getId)
                            .eq(FlowDefinition::getCategory, categoryValue))
                    .stream().map(FlowDefinition::getId)
                    .filter(Objects::nonNull).collect(Collectors.toSet());
        }
        Set<Long> keywordDefinitionIds = null;
        if (keywordValue != null) {
            keywordDefinitionIds = mapper.selectList(new LambdaQueryWrapper<FlowDefinition>()
                            .select(FlowDefinition::getId)
                            .like(FlowDefinition::getName, keywordValue))
                    .stream().map(FlowDefinition::getId)
                    .filter(Objects::nonNull).collect(Collectors.toSet());
        }
        return new TaskListFilter(categoryDefinitionIds, keywordValue, keywordDefinitionIds);
    }

    /**
     * 任务列表筛选条件。
     *
     * @param categoryDefinitionIds category 命中的定义 id；null 表示不限，空集表示分类没匹配到任何流程
     * @param keyword               模糊关键词；null 表示不限
     * @param keywordDefinitionIds  keyword 命中流程名的定义 id，与发起人姓名取 OR；空集表示流程名没命中
     */
    record TaskListFilter(Set<Long> categoryDefinitionIds, String keyword,
                          Set<Long> keywordDefinitionIds) {
        /**
         * category 是硬条件：指定了却没匹配到任何流程，整个结果必然为空，可提前短路。
         */
        boolean excludesAllDefinitions() {
            return categoryDefinitionIds != null && categoryDefinitionIds.isEmpty();
        }
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    /**
     * 把筛选条件落到实例查询上。
     *
     * <p>category 按 AND 收窄 definition id；keyword 的流程名与发起人姓名取 OR，
     * 用嵌套 and(...) 保证 OR 只在这一组内生效，不会把 category 的 AND 条件也并进去。
     */
    static void applyTaskFilter(LambdaQueryWrapper<SysFlowInstance> w, TaskListFilter filter) {
        if (filter == null) {
            return;
        }
        if (filter.categoryDefinitionIds() != null) {
            w.in(SysFlowInstance::getFlowDefinitionId, filter.categoryDefinitionIds());
        }
        if (filter.keyword() != null) {
            Set<Long> nameIds = filter.keywordDefinitionIds();
            w.and(kw -> {
                // 流程名命中了定义才拼 IN 那支；否则 in(空集) 恒假还带个 OR 前缀。
                // 没命中时只留发起人姓名这一支，等价于「流程名 OR 发起人」里的发起人部分。
                if (nameIds != null && !nameIds.isEmpty()) {
                    kw.in(SysFlowInstance::getFlowDefinitionId, nameIds).or();
                }
                kw.like(SysFlowInstance::getStartByName, filter.keyword());
            });
        }
    }

    /**
     * 筛出符合条件的运行中实例 id —— todo / unassigned 是按任务查的，先用实例条件收窄任务。
     */
    private Set<String> matchingInstanceIds(TaskListFilter filter) {
        if (filter == null) {
            return Set.of();
        }
        LambdaQueryWrapper<SysFlowInstance> w = new LambdaQueryWrapper<>();
        w.select(SysFlowInstance::getFlowableInstanceId)
                .eq(SysFlowInstance::getStatus, SysFlowInstance.STATUS_RUNNING);
        applyTaskFilter(w, filter);
        return instanceMapper.selectList(w).stream()
                .map(SysFlowInstance::getFlowableInstanceId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    private static <T> PageResponse<T> emptyTaskPage(long page, long size) {
        return new PageResponse<>(new ArrayList<>(), (int) page, (int) size, 0);
    }

    /**
     * 我的待办：走 bpm_ru_task（认领人是我、状态处理中）
     */
    private PageResponse<TaskItem> listTodoTasks(String username, long page, long size, TaskListFilter filter) {
        if (filter != null && filter.excludesAllDefinitions()) {
            return emptyTaskPage(page, size);
        }
        Page<BizTask> mpPage = new Page<>(page, size);
        LambdaQueryWrapper<BizTask> w = new LambdaQueryWrapper<>();
        w.eq(BizTask::getAssignee, username)
                .eq(BizTask::getTaskStatus, BizTask.STATUS_PROCESSING)
                .orderByDesc(BizTask::getCreateTime);
        if (filter != null) {
            Set<String> instanceIds = matchingInstanceIds(filter);
            if (instanceIds.isEmpty()) {
                return emptyTaskPage(page, size);
            }
            w.in(BizTask::getFlowProcInstId, instanceIds);
        }
        Page<BizTask> result = bizTaskMapper.selectPage(mpPage, w);

        ListLookup lookup = preloadByInstanceIds(result.getRecords().stream()
                .map(BizTask::getFlowProcInstId).toList());
        List<TaskItem> items = new ArrayList<>();
        for (BizTask task : result.getRecords()) {
            items.add(toTaskItem(List.of(task), false, lookup));
        }
        return new PageResponse<>(items, (int) page, (int) size, (int) result.getTotal());
    }

    /**
     * 我发起的：走 bpm_ru_flow_instance + bpm_ru_task（每个实例的当前任务）
     *
     * <p><b>必须在 SQL 里就把「没有在跑任务」的实例滤掉</b>：分页是数据库做的，
     * 先按实例翻出 10 条、再在内存里丢掉已结束的实例，返回的行数就会少于
     * {@code size}（前端表现为「一页只显示 6 条，但分页说 1-10 条」），
     * {@code total} 也还是实例总数而不是行数。
     */
    private PageResponse<TaskItem> listStartedTasks(String username, long page, long size,
                                                    TaskListFilter filter) {
        if (filter != null && filter.excludesAllDefinitions()) {
            return emptyTaskPage(page, size);
        }
        Page<SysFlowInstance> mpPage = new Page<>(page, size);
        LambdaQueryWrapper<SysFlowInstance> w = new LambdaQueryWrapper<>();
        w.eq(SysFlowInstance::getStartBy, UserUtils.currentUserId())
                .eq(SysFlowInstance::getStatus, SysFlowInstance.STATUS_RUNNING);
        applyTaskFilter(w, filter);
        w.orderByDesc(SysFlowInstance::getStartTime);
        Page<SysFlowInstance> result = instanceMapper.selectPage(mpPage, w);

        List<SysFlowInstance> records = result.getRecords();
        List<TaskItem> items = new ArrayList<>();
        if (records.isEmpty()) {
            return new PageResponse<>(items, (int) page, (int) size, (int) result.getTotal());
        }

        // 当前任务一次查完再按实例分组：逐行 findActiveTasks 是一页 10 次查询，
        // 并行分支多的时候还会翻倍
        Map<String, List<BizTask>> activeMap = new HashMap<>();
        List<String> instanceIds = records.stream()
                .map(SysFlowInstance::getFlowableInstanceId)
                .filter(Objects::nonNull)
                .toList();
        if (!instanceIds.isEmpty()) {
            List<BizTask> activeTasks = bizTaskMapper.selectList(new LambdaQueryWrapper<BizTask>()
                    .in(BizTask::getFlowProcInstId, instanceIds)
                    .in(BizTask::getTaskStatus, List.of(BizTask.STATUS_PENDING, BizTask.STATUS_PROCESSING))
                    .orderByDesc(BizTask::getCreateTime));
            for (BizTask task : activeTasks) {
                activeMap.computeIfAbsent(task.getFlowProcInstId(), key -> new ArrayList<>()).add(task);
            }
        }

        ListLookup lookup = preloadLookup(records);
        for (SysFlowInstance inst : records) {
            // 并行分支 / 会签时可能有多个当前任务 —— 全从 bpm_ru_task 取（待认领 + 处理中）
            List<BizTask> currentTasks = activeMap.getOrDefault(inst.getFlowableInstanceId(), List.of());
            if (currentTasks.isEmpty()) {
                // SQL 的 EXISTS 已经挡过一层，这里兜的是查实例与查任务之间被处理掉的实例
                continue;
            }
            items.add(toTaskItem(currentTasks, false, lookup));
        }
        return new PageResponse<>(items, (int) page, (int) size, (int) result.getTotal());
    }

    /**
     * 未认领：查 bpm_ru_task_candidate —— 候选池里有我（本人 / 职务 / 职级，以及老流程的角色）的待认领任务
     *
     * <p>候选标识来自登录时放进 JWT 的职务 / 角色 id 与职级值，不实时查人事表；
     * 展开规则见 {@link #candidateMatchCodes(AuthUser)}。
     */
    private PageResponse<TaskItem> listUnassignedTasks(String username, long page, long size,
                                                       TaskListFilter filter) {
        AuthUser me = UserUtils.currentUser();
        if (me == null) {
            return new PageResponse<>(new ArrayList<>(), (int) page, (int) size, 0);
        }
        if (filter != null && filter.excludesAllDefinitions()) {
            return emptyTaskPage(page, size);
        }

        CandidateMatchCodes codes = candidateMatchCodes(me);
        Set<String> instanceIds = filter == null ? null : matchingInstanceIds(filter);
        if (filter != null && instanceIds.isEmpty()) {
            return emptyTaskPage(page, size);
        }

        Page<BizTask> mpPage = new Page<>(page, size);
        Page<BizTask> result = bizTaskMapper.selectUnassignedTasks(mpPage, username,
                codes.roleCodes(), codes.positionCodes(), codes.positionLevels(), instanceIds);

        ListLookup lookup = preloadByInstanceIds(result.getRecords().stream()
                .map(BizTask::getFlowProcInstId).toList());
        List<TaskItem> items = new ArrayList<>();
        for (BizTask task : result.getRecords()) {
            items.add(toTaskItem(List.of(task), false, lookup));
        }
        return new PageResponse<>(items, (int) page, (int) size, (int) result.getTotal());
    }

    /**
     * 我的候选标识（逐个展开成「组织 id:标识」）—— 待认领列表与认领校验共用。
     */
    private record CandidateMatchCodes(Set<String> roleCodes,
                                       Set<String> positionCodes,
                                       Set<String> positionLevels) {
    }

    /**
     * 把 JWT 里的职务 / 角色 / 职级展开成候选池里存的那套编码。
     *
     * <p>候选行上的标识是「组织 id:标识」，所以这里把标识按组织展开成三份去 IN：
     * <pre>
     * 本部门       —— JWT 的 dept_id，就是当前岗位所在部门
     * 顶级部门     —— top_dept_id
     * 公司 / 子公司 —— subsidiary_id（没有就 company_id）
     * </pre>
     * 职务展开成 {@code 组织:职务id}，职级展开成 {@code 组织:职级}。
     *
     * <p><b>不需要再回 sys 查部门树</b>：token 只描述当前登录的那一个岗位，
     * 三个层级都已经在 JWT 里了。
     *
     * <p>角色候选已经下线，这里仍展开一份角色标识，是为了让老流程上残留的角色候选还能被认领。
     */
    private CandidateMatchCodes candidateMatchCodes(AuthUser me) {
        List<Long> orgIds = candidateOrgPrefixes(me);

        // 职务 + 职级（当前岗位的单值，按组织前缀展开）
        Set<String> positionCodes = new LinkedHashSet<>();
        Set<String> positionLevels = new LinkedHashSet<>();
        if (me.getPositionId() != null) {
            for (Long orgId : orgIds) {
                positionCodes.add(CandidateCodes.of(orgId, String.valueOf(me.getPositionId())));
            }
        }
        if (me.getPositionLevel() != null) {
            for (Long orgId : orgIds) {
                positionLevels.add(CandidateCodes.of(orgId, String.valueOf(me.getPositionLevel())));
            }
        }

        // 角色 = 岗位角色 + 额外角色（都从 {角色id:范围:部门id,部门id} 里取角色 id）
        // 只为老流程上残留的角色候选保留，新流程不会再产生这类候选
        Set<String> roleCodes = new LinkedHashSet<>();
        Set<Long> roleIds = RoleScope.roleIds(RoleScope.parseAll(me.getPostRoleCodes()));
        roleIds.addAll(RoleScope.roleIds(RoleScope.parseAll(me.getUserRoleCodes())));
        for (Long roleId : roleIds) {
            for (Long orgId : orgIds) {
                roleCodes.add(CandidateCodes.of(orgId, String.valueOf(roleId)));
            }
        }

        return new CandidateMatchCodes(roleCodes, positionCodes, positionLevels);
    }

    /**
     * 候选编码要拼的三个组织 id：当前岗位部门 / 顶级部门 / 公司（或子公司）
     *
     * <p>子公司没有值时说明挂在总公司下，就用公司 id。
     */
    private List<Long> candidateOrgPrefixes(AuthUser me) {
        List<Long> orgIds = new ArrayList<>(3);
        addOrgId(orgIds, me.getDeptId());
        addOrgId(orgIds, me.getTopDeptId());
        addOrgId(orgIds, me.getSubsidiaryId() != null && me.getSubsidiaryId() > 0
                ? me.getSubsidiaryId() : me.getCompanyId());
        return orgIds;
    }

    private void addOrgId(List<Long> orgIds, Long orgId) {
        if (orgId != null && orgId > 0 && !orgIds.contains(orgId)) {
            orgIds.add(orgId);
        }
    }

    // ==================== §13.5 getTask ====================

    @Override
    public TaskItem getTask(String taskRef) {
        String realTaskId = stripTaskPrefix(taskRef);
        BizTask task = bizTaskMapper.selectOne(new LambdaQueryWrapper<BizTask>()
                .eq(BizTask::getFlowTaskId, realTaskId)
                .last("LIMIT 1"));
        if (task == null) {
            throw new BizException("runtime.task.notfound");
        }
        return toTaskItem(List.of(task), true);
    }

    // ==================== §13.7 getCurrentTask ====================

    @Override
    public CurrentTaskResponse getCurrentTask(String instanceRef) {
        String realInstanceId = stripInstancePrefix(instanceRef);
        SysFlowInstance inst = findInstanceByFlowableId(realInstanceId);
        if (inst == null) {
            throw new BizException("runtime.process.notask");
        }
        // 并行分支 / 会签时可能有多个当前任务，响应里放最近的那个
        List<BizTask> currentTasks = findActiveTasks(inst.getFlowableInstanceId());
        if (currentTasks.isEmpty()) {
            throw new BizException("runtime.process.notask");
        }
        CurrentTaskResponse resp = new CurrentTaskResponse();
        resp.setTask(toTaskItem(currentTasks, true));
        return resp;
    }

    /**
     * 实例上还开着的任务（待认领 + 处理中）—— 走 {@code bpm_ru_task}
     *
     * <p>并行分支 / 会签时一个实例上可能有多个，按创建时间倒序（最近的在前）。
     * 引擎任务结束时 {@code BizTaskWriter} 会把状态改成完成 / 驳回 / 撤销，
     * 所以「还开着」就等于 {@code task_status in (0,1)}。
     */
    private List<BizTask> findActiveTasks(String flowableInstanceId) {
        if (flowableInstanceId == null) {
            return List.of();
        }
        return bizTaskMapper.selectList(new LambdaQueryWrapper<BizTask>()
                .eq(BizTask::getFlowProcInstId, flowableInstanceId)
                .in(BizTask::getTaskStatus, List.of(BizTask.STATUS_PENDING, BizTask.STATUS_PROCESSING))
                .orderByDesc(BizTask::getCreateTime));
    }

    /**
     * 多个当前任务的名称 —— 用逗号拼起来
     */
    private String joinTaskNames(List<BizTask> tasks) {
        return tasks.stream()
                .map(BizTask::getTaskName)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.joining(","));
    }

    /**
     * 多个当前任务的节点 key —— 用逗号拼起来
     */
    private String joinTaskKeys(List<BizTask> tasks) {
        return tasks.stream()
                .map(BizTask::getTaskDefKey)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.joining(","));
    }

    /**
     * 多个当前任务的处理人 —— 用逗号拼起来（还没认领的空着不算）
     */
    private String joinTaskAssignees(List<BizTask> tasks) {
        return tasks.stream()
                .map(BizTask::getAssignee)
                .filter(assignee -> assignee != null && !assignee.isBlank())
                .distinct()
                .collect(Collectors.joining(","));
    }

    /**
     * 列表页的批量预取结果：这一页用到的实例与流程定义
     *
     * <p>任务列表的每一行都要「实例 + 流程定义」，逐行回表就是 2N 次查询；
     * 一页 20 条 = 40 次，数据量大时每次还更慢。
     */
    private record ListLookup(Map<String, SysFlowInstance> instances,
                              Map<Long, FlowDefinition> definitions) {

        static final ListLookup EMPTY = new ListLookup(Map.of(), Map.of());

        SysFlowInstance instance(String flowableInstanceId) {
            return flowableInstanceId == null ? null : instances.get(flowableInstanceId);
        }

        FlowDefinition definition(Long definitionId) {
            return definitionId == null ? null : definitions.get(definitionId);
        }
    }

    /**
     * 按实例 id 批量取实例，再带上流程定义
     */
    private ListLookup preloadByInstanceIds(Collection<String> flowableInstanceIds) {
        List<String> ids = flowableInstanceIds == null ? List.of()
                : flowableInstanceIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return ListLookup.EMPTY;
        }
        return preloadLookup(instanceMapper.selectList(new LambdaQueryWrapper<SysFlowInstance>()
                .in(SysFlowInstance::getFlowableInstanceId, ids)));
    }

    /**
     * 已经拿到实例的那一页（「我发起的」），只补流程定义
     */
    private ListLookup preloadLookup(Collection<SysFlowInstance> instances) {
        Map<String, SysFlowInstance> instanceMap = new HashMap<>();
        Set<Long> definitionIds = new LinkedHashSet<>();
        for (SysFlowInstance inst : instances) {
            if (inst.getFlowableInstanceId() != null) {
                instanceMap.put(inst.getFlowableInstanceId(), inst);
            }
            if (inst.getFlowDefinitionId() != null) {
                definitionIds.add(inst.getFlowDefinitionId());
            }
        }

        Map<Long, FlowDefinition> definitionMap = new HashMap<>();
        if (!definitionIds.isEmpty()) {
            for (FlowDefinition def : baseMapper.selectBatchIds(definitionIds)) {
                definitionMap.put(def.getId(), def);
            }
        }
        return new ListLookup(instanceMap, definitionMap);
    }

    /**
     * 用 bpm_ru_task 组装 TaskItem（一行 = 一个任务）
     *
     * <p>并行分支 / 会签时一个实例上多个任务一起传进来：{@code taskName} / {@code taskKey} /
     * {@code taskAssignee} 用逗号拼起来，其余单值字段取最近创建的那个。
     */
    private TaskItem toTaskItem(List<BizTask> tasks, boolean withDetail) {
        return toTaskItem(tasks, withDetail, null);
    }

    /**
     * @param lookup 列表页批量预取的实例 / 定义；单条查询传 {@code null} 走实时回表
     */
    private TaskItem toTaskItem(List<BizTask> tasks, boolean withDetail, ListLookup lookup) {
        BizTask first = tasks.get(0);
        SysFlowInstance inst;
        FlowDefinition def;
        if (lookup == null) {
            inst = findInstanceByFlowableId(first.getFlowProcInstId());
            def = inst != null ? findDefinitionQuietly(inst.getFlowDefinitionId()) : null;
        } else {
            inst = lookup.instance(first.getFlowProcInstId());
            def = inst != null ? lookup.definition(inst.getFlowDefinitionId()) : null;
        }

        TaskItem item = new TaskItem();
        item.setId("TASK-" + first.getFlowTaskId());
        item.setBizTaskId(first.getId());
        item.setProcessInstanceId("PROC-" + (inst != null ? inst.getFlowableInstanceId() : first.getFlowProcInstId()));
        item.setFlowDefinitionId(inst != null ? inst.getFlowDefinitionId() : null);
        item.setFlowDefinitionName(def != null ? def.getName() : null);
        item.setFlowKey(def != null ? def.getFlowKey() : first.getFlowDefKey());
        item.setTaskName(joinTaskNames(tasks));
        item.setTaskKey(joinTaskKeys(tasks));
        item.setTaskAssignee(joinTaskAssignees(tasks));
        item.setStartBy(inst != null ? inst.getStartBy() : null);
        item.setStartByName(inst != null ? inst.getStartByName() : null);
        item.setAssignee(first.getAssignee());
        item.setAssigneeName(first.getAssignee());
        item.setSameAsStarter(first.getSameAsStarter());
        item.setCreateTime(first.getCreateTime());

        if (withDetail) {
            boolean active = first.getTaskStatus() != null
                    && (first.getTaskStatus() == BizTask.STATUS_PROCESSING
                    || first.getTaskStatus() == BizTask.STATUS_PENDING);
            // 还开着的任务（待认领 / 处理中）看实例当前变量；已办看任务自己提交时的快照。
            // 实例变量只回发起那份（去掉 start_ 前缀）—— 各审批节点的字段带节点前缀，
            // 平铺到一张 Map 里会互相覆盖，节点级数据走详情接口的 formData
            item.setVariables(active && inst != null
                    ? VariablePrefixes.startVariables(parseVariables(inst.getVariables()))
                    : new HashMap<>());
            item.setFormSchema(lookupFormSchema(
                    inst != null ? inst.getFlowDefinitionId() : null,
                    inst != null ? inst.getFlowVersionId() : null,
                    resolveFormKey(first, inst)));
            // 代办中只给「办理完成（交回）」；其余按节点配置 + 内置转办 / 代办
            item.setOperations(active && isDelegated(first.getFlowTaskId())
                    ? delegatedOperations() : resolveOperations(first, inst));
            item.setNodeHistories(buildNodeHistories(inst));
        }
        return item;
    }

    /**
     * 节点的表单标识：先用任务上落的 {@code form_key}，老数据没落才回查到节点配置表
     */
    private String resolveFormKey(BizTask task, SysFlowInstance inst) {
        if (task.getFormKey() != null) {
            return task.getFormKey();
        }
        return resolveFormKeyByElementId(
                findFlowableProcDefId(inst != null ? inst.getFlowVersionId() : null),
                task.getTaskDefKey());
    }

    /**
     * 节点可执行操作：先用任务上落的 {@code operations}（部署时的原始配置），
     * 老数据没落才回查到节点配置表的 {@code extension_json}
     *
     * <p>最后补上系统内置的 {@code transfer} 转办 / {@code delegate} 代办：
     * 这两个动作只换处理人、不改流程走向，任何任务都该能用，
     * 不该逼着每个流程重新发布一遍去配按钮。节点上已经配了的不会重复。
     *
     * <p>{@code return} 驳回也按同样思路补，但**只在确实退得回去时**补 ——
     * 第一个用户任务前面没有历史节点，给了按钮点开也是空列表。判定口径与
     * {@link #listReturnTargets} 一致（同一实例里已完成 / 已驳回、且当前不在跑的节点）。
     */
    private List<Operation> resolveOperations(BizTask task, SysFlowInstance inst) {
        List<Operation> configured;
        if (task.getOperations() != null) {
            configured = parseOperations(task.getOperations());
        } else {
            configured = new ArrayList<>();
        }
        if (configured.isEmpty()) {
//            configured = resolveOperationsByElementId(
//                    findFlowableProcDefId(inst != null ? inst.getFlowVersionId() : null),
//                    task.getTaskDefKey());
            configured.add(OperationEnum.PASS.toDto());
        }
        // 只有还开着的任务才补内置动作 —— 已办任务的按钮没有意义
        boolean active = task.getTaskStatus() != null
                && (task.getTaskStatus() == BizTask.STATUS_PENDING
                || task.getTaskStatus() == BizTask.STATUS_PROCESSING);
        if (active) {
            List<OperationEnum> builtins = new ArrayList<>();
            // 顺序决定按钮顺序：驳回紧跟在「通过 / 拒绝」后面，转办 / 代办放最后
            if (hasReturnTarget(task)) {
                builtins.add(OperationEnum.RETURN);
            }
            builtins.add(OperationEnum.TRANSFER);
            builtins.add(OperationEnum.DELEGATE);
            builtins.add(OperationEnum.REJECT);
            for (OperationEnum builtin : builtins) {
                Operation auto = builtin.toDto();
                auto.setBuiltin(true);
                configured.add(auto);
            }
        }
        return configured;
    }

    /**
     * 这个任务有没有可驳回的历史节点 —— 「驳回」按钮的显隐用它
     *
     * <p>口径与 {@link #listReturnTargets} 完全一致：同一实例里已完成 / 已驳回的任务，
     * 且该节点当前不在跑（并行分支上还开着的节点不能当目标）。判定只取 {@code task_def_key}，
     * 不装配完整列表，列表页每个任务调一次也不会拖慢接口。
     */
    private boolean hasReturnTarget(BizTask task) {
        if (task.getFlowProcInstId() == null || task.getTaskDefKey() == null) {
            return false;
        }
        Set<String> activeKeys = new LinkedHashSet<>();
        for (BizTask activeTask : findActiveTasks(task.getFlowProcInstId())) {
            if (activeTask.getTaskDefKey() != null) {
                activeKeys.add(activeTask.getTaskDefKey());
            }
        }
        List<BizTask> done = bizTaskMapper.selectList(new LambdaQueryWrapper<BizTask>()
                .select(BizTask::getTaskDefKey)
                .eq(BizTask::getFlowProcInstId, task.getFlowProcInstId())
                .in(BizTask::getTaskStatus,
                        List.of(BizTask.STATUS_COMPLETED, BizTask.STATUS_REJECTED))
                .orderByDesc(BizTask::getId));
        return done.stream().anyMatch(row -> row.getTaskDefKey() != null
                && !activeKeys.contains(row.getTaskDefKey()));
    }

    /**
     * 代办中的任务只给一个「办理完成（交回）」—— 转办 / 驳回 / 拒绝由原处理人决定
     */
    private List<Operation> delegatedOperations() {
        Operation op = new Operation();
        op.setCode(OperationEnum.PASS.getCode());
        op.setName("办理完成（交回）");
        op.setButtonType("primary");
        op.setIcon("CheckCircleOutlined");
        op.setBuiltin(true);
        return List.of(op);
    }

    /**
     * 当前任务是否在代办中（被委派、还没交回）
     */
    private boolean isDelegated(String flowTaskId) {
        Task flowTask = findFlowTask(flowTaskId);
        return flowTask != null && flowTask.getDelegationState() == DelegationState.PENDING;
    }

    /**
     * 历史节点：bpm_ru_task 里已完成 / 已驳回的任务 + 启动节点；按 createTime asc 排序
     */
    private List<NodeHistoryItem> buildNodeHistories(SysFlowInstance inst) {
        List<NodeHistoryItem> histories = new ArrayList<>();
        if (inst == null) {
            return histories;
        }

        // 启动节点
        NodeHistoryItem start = new NodeHistoryItem();
        start.setTaskKey(NODE_START_ID);
        start.setTaskName("启动");
        start.setCompletedAt(inst.getStartTime());
        // 发起人：实例镜像上记了登录名，不用再查用户服务
        start.setCompletedBy(inst.getStartByName());
        start.setCompletedByName(inst.getStartByName());
        // 发起表单 = 版本的初始表单
        FlowVersion version = inst.getFlowVersionId() == null
                ? null : versionMapper.selectById(inst.getFlowVersionId());
        SysForm startForm = resolveStartForm(findDefinitionQuietly(inst.getFlowDefinitionId()), version);
        start.setFormSchema(startForm != null ? startForm.getFormSchema() : null);
        start.setVariables(new HashMap<>());
        histories.add(start);

        // 已完成 / 已驳回的 userTask
        List<BizTask> done = bizTaskMapper.selectList(new LambdaQueryWrapper<BizTask>()
                .eq(BizTask::getFlowProcInstId, inst.getFlowableInstanceId())
                .in(BizTask::getTaskStatus, List.of(BizTask.STATUS_COMPLETED, BizTask.STATUS_REJECTED))
                .orderByAsc(BizTask::getCreateTime));
        for (BizTask task : done) {
            NodeHistoryItem hi = new NodeHistoryItem();
            hi.setTaskKey(task.getTaskDefKey());
            hi.setTaskName(task.getTaskName());
            hi.setCompletedAt(task.getCompleteTime());
            hi.setCompletedBy(task.getAssignee());
            hi.setCompletedByName(task.getAssignee());
            // 表单标识：任务上落的 form_key 优先，老数据回查节点配置表
            hi.setFormSchema(lookupFormSchema(
                    inst.getFlowDefinitionId(), inst.getFlowVersionId(), resolveFormKey(task, inst)));
            // 该节点提交时的变量快照：直接读 bpm_ru_task.variables（任务处理时落的），去掉节点前缀
            hi.setVariables(VariablePrefixes.activityVariables(
                    parseVariables(task.getVariables()), task.getTaskDefKey()));
            histories.add(hi);
        }
        return histories;
    }

    private String findFlowableProcDefId(Long versionId) {
        if (versionId == null) {
            return null;
        }
        FlowVersion v = versionMapper.selectById(versionId);
        return v != null ? v.getFlowableProcessDefId() : null;
    }

    /**
     * 按 elementId 取节点配置（{@code bpm_process_def_node}）—— 部署时解析 BPMN 落库的那份
     */
    private BpmnProcessDefNode findDefNode(String flowableProcDefId, String elementId) {
        if (flowableProcDefId == null || elementId == null) {
            return null;
        }
        return nodeMapper.selectOne(new LambdaQueryWrapper<BpmnProcessDefNode>()
                .eq(BpmnProcessDefNode::getProcDefId, flowableProcDefId)
                .eq(BpmnProcessDefNode::getNodeId, elementId)
                .last("LIMIT 1"));
    }

    /**
     * 节点的表单标识：读 {@code bpm_process_def_node.form_key}，不再解析 BpmnModel
     */
    private String resolveFormKeyByElementId(String flowableProcDefId, String elementId) {
        BpmnProcessDefNode node = findDefNode(flowableProcDefId, elementId);
        return node != null ? node.getFormKey() : null;
    }

    /**
     * 节点可执行操作：读 {@code bpm_process_def_node.extension_json} 的 {@code operation} 键
     *
     * <p>部署时 {@code BpmnNodeParser} 把 {@code <flowable:operation/>} 扩展元素原样收进去了
     * （多个是 List、单个是 Map），这里统一成列表，配置顺序就是设计器里的顺序。
     * 没有扩展元素的老流程返回空列表（前端按目录兜底或不显示按钮）。
     */
    private List<Operation> resolveOperationsByElementId(String flowableProcDefId, String elementId) {
        BpmnProcessDefNode node = findDefNode(flowableProcDefId, elementId);
        if (node == null || node.getExtensionJson() == null || node.getExtensionJson().isBlank()) {
            return new ArrayList<>();
        }
        Map<String, Object> extension;
        try {
            extension = objectMapper.readValue(node.getExtensionJson(),
                    new TypeReference<Map<String, Object>>() {
                    });
        } catch (Exception e) {
            log.warn("解析节点扩展属性失败: procDefId={}, elementId={}", flowableProcDefId, elementId, e);
            return new ArrayList<>();
        }
        Object raw = extension.get(BpmnNodeParser.EXT_OPERATION);
        List<?> configs;
        if (raw instanceof List<?> list) {
            configs = list;
        } else if (raw instanceof Map<?, ?>) {
            configs = List.of(raw);
        } else {
            // 没有 <flowable:operation/> 扩展元素的老流程：退回 flowable:operations="pass,reject" 属性
            return operationsFromCodes(stringValue(extension.get(EXT_OPERATIONS_ATTR)));
        }

        List<Operation> operations = new ArrayList<>();
        for (Object config : configs) {
            if (!(config instanceof Map<?, ?> map)) {
                continue;
            }
            Operation op = new Operation();
            op.setCode(stringValue(map.get("code")));
            op.setName(stringValue(map.get("name")));
            op.setButtonType(stringValue(map.get("buttonType")));
            op.setIcon(stringValue(map.get("icon")));
            if (op.getCode() != null) {
                operations.add(op);
            }
        }
        return operations;
    }

    /**
     * 逗号分隔的操作 code → Operation 列表（按 {@link OperationEnum} 目录展开）
     */
    private List<Operation> operationsFromCodes(String commaSeparated) {
        List<Operation> operations = new ArrayList<>();
        if (commaSeparated == null || commaSeparated.isBlank()) {
            return operations;
        }
        for (String raw : commaSeparated.split(",")) {
            OperationEnum e = OperationEnum.fromCode(raw.trim());
            if (e != null) {
                operations.add(e.toDto());
            }
        }
        return operations;
    }

    /**
     * 按 (flowId, versionId, formKey) 查 bpm_form 并返回其 schema
     */
    private String lookupFormSchema(Long flowId, Long versionId, String formKey) {
        if (flowId == null || versionId == null || formKey == null) {
            return null;
        }
        SysForm form = formMapper.selectOne(new LambdaQueryWrapper<SysForm>()
                .eq(SysForm::getFlowId, flowId)
                .eq(SysForm::getVersionId, versionId)
                .eq(SysForm::getFormKey, formKey)
                .last("LIMIT 1"));
        return form != null ? form.getFormSchema() : null;
    }

    // ==================== §13.7 listOperations (设计器操作目录) ====================

    @Override
    public List<Operation> listOperations() {
        // 系统全量支持的操作目录；与 BPMN 节点 flowable.operations 字段的 code 取值保持一致。
        // pass / reject / return 影响流程走向，由节点按需配置；
        // transfer / delegate 只换处理人，运行中的任务默认都会带上（见 resolveOperations）
        return Arrays.stream(OperationEnum.values())
                .map(OperationEnum::toDto)
                .toList();
    }

    // ==================== §13.6 approve ====================

    @Override
    @Transactional
    public ApprovalResult approve(String taskRef, ApprovalParams params) {
        String realTaskId = stripTaskPrefix(taskRef);
        // 任务信息读 bpm_ru_task：引擎任务 = 同一份数据，只是业务表多了单据 / 候选 / 结果
        BizTask task = findBizTaskByFlowTaskId(realTaskId);
        if (task == null) {
            throw new BizException("runtime.task.notfound");
        }
        String action = params.getAction();
//        if (!OperationEnum.SUPPORTED_CODES.contains(action)) {
//            throw new BizException("runtime.task.actioninvalid");
//        }

        UserInfo userInfo = userFeignClient.getById(UserUtils.currentUserId());
        String currentUsername = userInfo.getUsername();
        if (task.getAssignee() != null && !task.getAssignee().equals(currentUsername)) {
            throw new BizException("runtime.task.noauth");
        }

        Task flowTask = findFlowTask(realTaskId);
        if (flowTask == null) {
            throw new BizException("TASK-404", "bpm.error.task.ended.or.not.found");
        }
        // 代办中的任务只能「办理完成」交回原处理人：转办 / 再代办 / 驳回 / 拒绝都留给 owner 决定
        boolean delegated = flowTask.getDelegationState() == DelegationState.PENDING;
        if (delegated && !OperationEnum.PASS.getCode().equals(action)) {
            throw new BizException("TASK-413", "bpm.error.delegated.task.return.rule");
        }
        // 申请人与处理人是同一人：策略为 forbid 时不允许本人审批。
        // 只约束最终决定（通过 / 拒绝）—— 转办 / 代办 / 驳回本来就是绕开同人限制的出口
        boolean finalDecision = OperationEnum.PASS.getCode().equals(action)
                || OperationEnum.REJECT.getCode().equals(action);
        if (finalDecision && sameAssigneeHandler.policy() == SameAssigneePolicy.FORBID
                && sameAssigneeHandler.isStarter(task.getFlowProcInstId(), currentUsername)) {
            throw new BizException("TASK-403", "bpm.error.self.approve.forbidden");
        }

        // 附件：本次上传的临时附件绑到任务上，所有动作同一口径
        bindAttachments(task, params);

        return switch (action) {
            case "transfer" -> transfer(task, params, currentUsername);
            case "delegate" -> delegate(task, params, currentUsername);
            case "return" -> returnToNode(task, params, currentUsername);
            case "reject" -> rejectProcess(task, params, currentUsername);
            default -> delegated
                    ? finishDelegated(task, params, currentUsername, flowTask)
                    : passTask(task, params, currentUsername);
        };
    }

    /**
     * 通过：引擎 complete，之后按 bpm_ru_task 里的新任务判断流程是否结束
     */
    private ApprovalResult passTask(BizTask task, ApprovalParams params, String currentUsername) {
        Map<String, Object> vars = buildApprovalVariables(task, params);
        identityService.setAuthenticatedUserId(currentUsername);
        try {
            taskService.complete(task.getFlowTaskId(), vars);
        } finally {
            identityService.setAuthenticatedUserId(null);
        }

        // 注意：complete 返回时，「处理人 = 发起人」的节点已经按策略自动跳完了
        // （TASK_CREATED 事件在 BizTaskEventListener 里触发），
        // 因此下面读到的 next 是最终停下来的那个节点。
        SysFlowInstance inst = findInstanceByFlowableId(task.getFlowProcInstId());
        List<BizTask> nextTasks = findActiveTasks(task.getFlowProcInstId());
        BizTask next = nextTasks.isEmpty() ? null : nextTasks.get(0);

        if (next == null && inst != null) {
            // 流程结束：最终结果 = 本次审批的 action（pass）
            instanceMapper.update(null, new LambdaUpdateWrapper<SysFlowInstance>()
                    .eq(SysFlowInstance::getId, inst.getId())
                    .set(SysFlowInstance::getStatus, SysFlowInstance.STATUS_FINISHED)
                    .set(SysFlowInstance::getResult, params.getAction())
                    .set(SysFlowInstance::getEndTime, new Date()));
        }

        ApprovalResult result = baseResult(task, params.getAction(), params.getVariables());
        result.setFinished(next == null);
        result.setNextTaskKey(next == null ? null : next.getTaskDefKey());
        return result;
    }

    /**
     * 代办完成：被委派人办完，任务交回原处理人（resolveTask），流程本身不动
     */
    private ApprovalResult finishDelegated(BizTask task, ApprovalParams params,
                                           String currentUsername, Task flowTask) {
        Map<String, Object> vars = buildApprovalVariables(task, params);
        identityService.setAuthenticatedUserId(currentUsername);
        try {
            taskService.resolveTask(task.getFlowTaskId(), vars);
        } finally {
            identityService.setAuthenticatedUserId(null);
        }
        // 代办人的意见单独留一条：owner 最终提交时 bpm_ru_task.remark 会被覆盖
        writeTaskLog(task, BizTaskLog.ACTION_DELEGATE_FINISH, currentUsername,
                flowTask.getOwner(), null, null, params.getComment());

        ApprovalResult result = baseResult(task, params.getAction(), params.getVariables());
        result.setFinished(false);
        // 交回后还是同一个节点，接下来由 owner 处理
        result.setNextTaskKey(task.getTaskDefKey());
        return result;
    }

    /**
     * 转办：任务处理人换成别人，任务本身不动
     */
    private ApprovalResult transfer(BizTask task, ApprovalParams params, String currentUsername) {
        String target = requireTargetAssignee(params, currentUsername);
        taskService.setAssignee(task.getFlowTaskId(), target);
        writeTaskLog(task, BizTaskLog.ACTION_TRANSFER, currentUsername, target,
                null, null, params.getComment());

        ApprovalResult result = baseResult(task, params.getAction(), params.getVariables());
        result.setFinished(false);
        result.setNextTaskKey(task.getTaskDefKey());
        return result;
    }

    /**
     * 代办：委派他人代办（原处理人留在 owner 上），办完再交回原处理人
     */
    private ApprovalResult delegate(BizTask task, ApprovalParams params, String currentUsername) {
        String target = requireTargetAssignee(params, currentUsername);
        taskService.delegateTask(task.getFlowTaskId(), target);
        writeTaskLog(task, BizTaskLog.ACTION_DELEGATE, currentUsername, target,
                null, null, params.getComment());

        ApprovalResult result = baseResult(task, params.getAction(), params.getVariables());
        result.setFinished(false);
        result.setNextTaskKey(task.getTaskDefKey());
        return result;
    }

    /**
     * 驳回：把当前任务退回到指定节点（不传目标时退到上一个已完成节点）
     *
     * <p>引擎侧用 {@code changeActivityState} 直接跳转，不依赖 BPMN 里有没有配驳回网关，
     * 所以已发布的老流程也能用。当前任务行按「驳回」收尾，目标节点由引擎重新创建任务。
     */
    private ApprovalResult returnToNode(BizTask task, ApprovalParams params, String currentUsername) {
        String instanceId = task.getFlowProcInstId();
        String targetKey = params.getTargetTaskKey();
        String targetName;
        if (targetKey == null || targetKey.isBlank()) {
            List<ReturnTargetData> targets = listReturnTargets("PROC-" + instanceId);
            if (targets.isEmpty()) {
                throw new BizException("TASK-411", "bpm.error.no.reject.history.node");
            }
            targetKey = targets.get(0).getTaskKey();
            targetName = targets.get(0).getTaskName();
        } else {
            targetName = findTaskName(instanceId, targetKey);
        }
        if (targetKey.equals(task.getTaskDefKey())) {
            throw new BizException("TASK-411", "bpm.error.reject.current.node.forbidden");
        }

        // 先收尾当前任务行：changeActivityState 删任务时会派发 TASK_DELETED，
        // 已驳回的行不会被覆盖（BizTaskWriter#onTaskDeleted 只改待认领 / 处理中的）
        finishTaskRow(task, BizTask.STATUS_REJECTED, "return", params.getComment());
        writeTaskLog(task, BizTaskLog.ACTION_RETURN, currentUsername, null,
                targetKey, targetName, params.getComment());

        try {
            flowableRuntimeService.createChangeActivityStateBuilder()
                    .processInstanceId(instanceId)
                    .moveActivityIdTo(task.getTaskDefKey(), targetKey)
                    .changeState();
        } catch (Exception e) {
            log.warn("驳回失败: task={}, target={}", task.getFlowTaskId(), targetKey, e);
            throw new BizException("TASK-410", "bpm.error.reject.node.unsupported");
        }

        ApprovalResult result = baseResult(task, params.getAction(), params.getVariables());
        result.setFinished(false);
        result.setNextTaskKey(targetKey);
        return result;
    }

    /**
     * 拒绝：当前任务按「驳回」收尾，整个流程终止（不再生成新任务）
     */
    private ApprovalResult rejectProcess(BizTask task, ApprovalParams params, String currentUsername) {
        String instanceId = task.getFlowProcInstId();
        finishTaskRow(task, BizTask.STATUS_REJECTED, "reject", params.getComment());
        writeTaskLog(task, BizTaskLog.ACTION_REJECT, currentUsername, null, null, null,
                params.getComment());

        String reason = params.getComment() == null || params.getComment().isBlank()
                ? "拒绝" : "拒绝: " + params.getComment();
        flowableRuntimeService.deleteProcessInstance(instanceId, reason);

        SysFlowInstance inst = findInstanceByFlowableId(instanceId);
        if (inst != null) {
            instanceMapper.update(null, new LambdaUpdateWrapper<SysFlowInstance>()
                    .eq(SysFlowInstance::getId, inst.getId())
                    .set(SysFlowInstance::getStatus, SysFlowInstance.STATUS_FINISHED)
                    .set(SysFlowInstance::getResult, "reject")
                    .set(SysFlowInstance::getEndTime, new Date()));
        }

        ApprovalResult result = baseResult(task, params.getAction(), params.getVariables());
        result.setFinished(true);
        result.setNextTaskKey(null);
        return result;
    }

    // ==================== §13.13 撤销流程实例 ====================

    @Override
    @Transactional
    public ApprovalResult cancelInstance(String instanceRef, String comment) {
        String realInstanceId = stripInstancePrefix(instanceRef);
        SysFlowInstance inst = findInstanceByFlowableId(realInstanceId);
        if (inst == null) {
            throw new BizException("runtime.process.notfound");
        }
        Long userId = UserUtils.currentUserId();
        if (inst.getStartBy() == null || !inst.getStartBy().equals(userId)) {
            throw new BizException("TASK-403", "bpm.error.cancel.initiator.only");
        }
        if (inst.getStatus() != null && inst.getStatus() != SysFlowInstance.STATUS_RUNNING) {
            throw new BizException("TASK-412", "bpm.error.process.ended.cancel.forbidden");
        }

        String username = UserUtils.currentUsername();
        Date now = new Date();
        // 还开着的任务全部收尾；先改状态，随后 deleteProcessInstance 派发的
        // TASK_DELETED 就不会再覆盖（BizTaskWriter#onTaskDeleted 只改待认领 / 处理中的）
        for (BizTask task : findActiveTasks(realInstanceId)) {
            bizTaskMapper.update(null, new LambdaUpdateWrapper<BizTask>()
                    .eq(BizTask::getId, task.getId())
                    .set(BizTask::getTaskStatus, BizTask.STATUS_CANCELLED)
                    .set(BizTask::getApproveResult, "cancel")
                    .set(BizTask::getRemark, comment)
                    .set(BizTask::getCompleteTime, now));
        }

        BizTaskLog logRow = new BizTaskLog();
        logRow.setFlowProcInstId(realInstanceId);
        logRow.setAction(BizTaskLog.ACTION_CANCEL);
        logRow.setFromUser(username);
        logRow.setComment(comment);
        logRow.setCreateTime(now);
        taskLogMapper.insert(logRow);

        flowableRuntimeService.deleteProcessInstance(realInstanceId,
                comment == null || comment.isBlank() ? "撤销" : "撤销: " + comment);

        instanceMapper.update(null, new LambdaUpdateWrapper<SysFlowInstance>()
                .eq(SysFlowInstance::getId, inst.getId())
                .set(SysFlowInstance::getStatus, SysFlowInstance.STATUS_CANCELLED)
                .set(SysFlowInstance::getResult, "cancel")
                .set(SysFlowInstance::getEndTime, now));

        ApprovalResult result = new ApprovalResult();
        result.setProcessInstanceId("PROC-" + realInstanceId);
        result.setAction("cancel");
        result.setFinished(true);
        return result;
    }

    // ==================== §13.13 驳回目标节点 ====================

    @Override
    public List<ReturnTargetData> listReturnTargets(String instanceRef) {
        String realInstanceId = stripInstancePrefix(instanceRef);
        SysFlowInstance inst = findInstanceByFlowableId(realInstanceId);
        if (inst == null) {
            throw new BizException("runtime.process.notfound");
        }

        // 当前还在跑的节点不能作为驳回目标
        Set<String> activeKeys = new LinkedHashSet<>();
        for (BizTask task : findActiveTasks(realInstanceId)) {
            if (task.getTaskDefKey() != null) {
                activeKeys.add(task.getTaskDefKey());
            }
        }

        List<BizTask> done = bizTaskMapper.selectList(new LambdaQueryWrapper<BizTask>()
                .eq(BizTask::getFlowProcInstId, realInstanceId)
                .in(BizTask::getTaskStatus,
                        List.of(BizTask.STATUS_COMPLETED, BizTask.STATUS_REJECTED))
                .orderByDesc(BizTask::getCompleteTime)
                .orderByDesc(BizTask::getId));

        // 同一节点走过多次（被驳回过）只保留最近一次；列表按最近完成时间倒序，
        // 前端默认选第一条就是「上一个节点」
        List<ReturnTargetData> targets = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (BizTask task : done) {
            String key = task.getTaskDefKey();
            if (key == null || activeKeys.contains(key) || !seen.add(key)) {
                continue;
            }
            ReturnTargetData target = new ReturnTargetData();
            target.setTaskKey(key);
            target.setTaskName(task.getTaskName());
            target.setAssignee(task.getAssignee());
            target.setCompleteTime(task.getCompleteTime());
            targets.add(target);
        }
        return targets;
    }

    // ==================== §13.6 审批辅助 ====================

    /**
     * 审批表单变量 + 动作 / 意见（按节点加前缀，同一实例上多个节点同名字段互不覆盖）
     */
    private Map<String, Object> buildApprovalVariables(BizTask task, ApprovalParams params) {
        String activityPrefix = VariablePrefixes.activityPrefix(task.getTaskDefKey());
        Map<String, Object> vars = VariablePrefixes.prefixForActivity(
                params.getVariables(), task.getTaskDefKey());
        vars.put(activityPrefix == null ? VAR_ACTION : activityPrefix + VAR_ACTION, params.getAction());
        if (params.getComment() != null) {
            vars.put(activityPrefix == null ? VAR_COMMENT : activityPrefix + VAR_COMMENT, params.getComment());
        }
        // 退回目标是路由指令，BPMN 按 ${targetTaskKey} 读，不加前缀
        if (params.getTargetTaskKey() != null) {
            vars.put("targetTaskKey", params.getTargetTaskKey());
        }
        return vars;
    }

    /**
     * 审批附件：把本次上传的临时附件绑到任务上，并累加实例附件数
     *
     * <p>放在同一事务里 —— 绑定失败（附件被别人用了 / 不存在）整个审批回滚，
     * 不会出现「批了但附件丢了」。
     */
    private void bindAttachments(BizTask task, ApprovalParams params) {
        fileService.bindToTask(params.getAttachmentIds(), task.getId());

        // 节点表单里 Upload 字段上传的文件（extAttachmentIds）：绑到当前任务，
        // 不写 bpm_ru_task.attachment_ids —— 表单里的附件属于表单本身，不进「附件」页。
        fileService.bindToTask(params.getExtAttachmentIds(), task.getId());

        // 任务行上留一份 id 数组：实例附件聚合按节点顺序读这一列
        String attachmentIdsJson = toIdsJson(params.getAttachmentIds());
        if (attachmentIdsJson != null) {
            bizTaskMapper.update(null, new LambdaUpdateWrapper<BizTask>()
                    .eq(BizTask::getId, task.getId())
                    .set(BizTask::getAttachmentIds, attachmentIdsJson));
        }

        // 附件总数按本次审批新传的附件累加（extAttachmentIds 不计入）——
        // 详情页「附件」页签一进页面就要显示数字，不能等附件列表接口
        int addedAttachments = normalizeIds(params.getAttachmentIds()).size();
        SysFlowInstance inst = findInstanceByFlowableId(task.getFlowProcInstId());
        if (inst != null && addedAttachments > 0) {
            instanceMapper.update(null, new LambdaUpdateWrapper<SysFlowInstance>()
                    .eq(SysFlowInstance::getId, inst.getId())
                    .setSql("attachment_count = attachment_count + " + addedAttachments));
        }
    }

    /**
     * 收尾任务行（驳回 / 拒绝这类不经过引擎 TASK_COMPLETED 的动作）
     *
     * <p>只改状态相关的四列：任务实体是本次事务里最早读出来的，
     * 用 {@code updateById} 会把中途绑定的附件 id 等改动覆盖回去。
     */
    private void finishTaskRow(BizTask task, int status, String approveResult, String remark) {
        Date now = new Date();
        bizTaskMapper.update(null, new LambdaUpdateWrapper<BizTask>()
                .eq(BizTask::getId, task.getId())
                .set(BizTask::getTaskStatus, status)
                .set(BizTask::getApproveResult, approveResult)
                .set(BizTask::getRemark, remark)
                .set(BizTask::getCompleteTime, now));
        task.setTaskStatus(status);
        task.setApproveResult(approveResult);
        task.setRemark(remark);
        task.setCompleteTime(now);
    }

    /**
     * 写一条流转日志
     */
    private void writeTaskLog(BizTask task, String action, String fromUser, String toUser,
                              String targetNodeKey, String targetNodeName, String comment) {
        BizTaskLog row = new BizTaskLog();
        row.setFlowProcInstId(task.getFlowProcInstId());
        row.setFlowTaskId(task.getFlowTaskId());
        row.setBizTaskId(task.getId());
        row.setTaskDefKey(task.getTaskDefKey());
        row.setTaskName(task.getTaskName());
        row.setAction(action);
        row.setFromUser(fromUser);
        row.setToUser(toUser);
        row.setTargetNodeKey(targetNodeKey);
        row.setTargetNodeName(targetNodeName);
        row.setComment(comment);
        row.setCreateTime(new Date());
        taskLogMapper.insert(row);
    }

    /**
     * 转办 / 代办的目标用户：必须传、不能是自己、必须是本租户存在的用户
     */
    private String requireTargetAssignee(ApprovalParams params, String currentUsername) {
        String target = params.getTargetAssignee();
        if (target == null || target.isBlank()) {
            throw new BizException("TASK-414", "bpm.error.delegate.assignee.required");
        }
        target = target.trim();
        if (target.equals(currentUsername)) {
            throw new BizException("TASK-414", "bpm.error.delegate.to.self.forbidden");
        }
        Long tenantId = UserUtils.currentTenantId();
        UserInfo user = tenantId == null ? null : userFeignClient.getByUsername(tenantId, target);
        if (user == null) {
            throw new BizException("TASK-414", "处理人不存在：" + target);
        }
        return target;
    }

    /**
     * 引擎任务（判委派状态 / 任务是否还开着）；已结束返回 null
     */
    private Task findFlowTask(String taskId) {
        try {
            return taskService.createTaskQuery().taskId(taskId).singleResult();
        } catch (Exception e) {
            log.warn("查询引擎任务失败: {}", taskId, e);
            return null;
        }
    }

    /**
     * 节点名称：取该节点最近一条任务上的名字，取不到用 key 顶
     */
    private String findTaskName(String instanceId, String taskDefKey) {
        BizTask row = bizTaskMapper.selectOne(new LambdaQueryWrapper<BizTask>()
                .eq(BizTask::getFlowProcInstId, instanceId)
                .eq(BizTask::getTaskDefKey, taskDefKey)
                .orderByDesc(BizTask::getCreateTime)
                .last("LIMIT 1"));
        return row != null && row.getTaskName() != null ? row.getTaskName() : taskDefKey;
    }

    private ApprovalResult baseResult(BizTask task, String action, Map<String, Object> variables) {
        ApprovalResult result = new ApprovalResult();
        result.setTaskId("TASK-" + task.getFlowTaskId());
        result.setProcessInstanceId("PROC-" + task.getFlowProcInstId());
        result.setAction(action);
        result.setVariables(variables);
        return result;
    }

    // ==================== §13.10 认领任务（签收） ====================

    @Override
    @Transactional
    public ClaimResult claim(String taskRef) {
        String realTaskId = stripTaskPrefix(taskRef);
        BizTask task = findBizTaskByFlowTaskId(realTaskId);
        if (task == null) {
            throw new BizException("TASK-404", "bpm.error.task.not.found");
        }
        String username = UserUtils.currentUsername();
        if (username == null) {
            throw new BizException("TASK-404", "bpm.error.task.not.found");
        }
        String currentAssignee = task.getAssignee();
        if (currentAssignee != null && !currentAssignee.isBlank() && !currentAssignee.equals(username)) {
            // 已经被别人认领了
            throw new BizException("TASK-409", "bpm.error.task.claimed");
        }
        if (currentAssignee == null || currentAssignee.isBlank()) {
            // 认领前校验候选范围：不在候选池里的人不能靠任务 id 直接把任务抢走
            requireClaimable(task, username);
            // 认领 —— Flowable 会发 TASK_ASSIGNED 事件，bpm_ru_task 随之更新（处理人 / 状态 / 认领时间）
            taskService.setAssignee(realTaskId, username);
        }

        ClaimResult result = new ClaimResult();
        result.setTaskId("TASK-" + realTaskId);
        result.setProcessInstanceId("PROC-" + task.getFlowProcInstId());
        result.setAssignee(username);
        result.setAssigneeName(username);
        return result;
    }

    /**
     * 认领前置校验：当前用户必须在这个任务的候选池里。
     *
     * <p>待认领列表只展示命中自己的任务，但接口是暴露的 —— 拿到别人的任务 id 直接调认领，
     * 会绕过候选范围把任务挂到自己名下。这里用与列表完全相同的谓词再判一次
     * （{@link BizTaskMapper#countClaimableCandidates}），保证「列表里看得见」和「能认领」一致。
     *
     * <p>候选标识取自 JWT（职务 id / 职级 / 角色），与待认领列表同源：
     * 登录后岗位被调整的，需要重新登录刷新 token 才能认领新范围内的任务。
     */
    private void requireClaimable(BizTask task, String username) {
        AuthUser me = UserUtils.currentUser();
        if (me == null) {
            throw new BizException("TASK-403", "bpm.error.user.info.missing");
        }
        CandidateMatchCodes codes = candidateMatchCodes(me);
        int matched = bizTaskMapper.countClaimableCandidates(task.getId(), username,
                codes.roleCodes(), codes.positionCodes(), codes.positionLevels());
        if (matched > 0) {
            return;
        }
        // 候选池是空数组（节点没配候选、或候选解析出来没人）时谁都认领不了，只能走指派
        Long candidates = candidateMapper.selectCount(new LambdaQueryWrapper<BizTaskCandidate>()
                .eq(BizTaskCandidate::getBizTaskId, task.getId()));
        if (candidates == null || candidates == 0) {
            throw new BizException("TASK-403", "bpm.error.no.candidate.assignee");
        }
        throw new BizException("TASK-403", "bpm.error.not.candidate");
    }

    // ==================== §13.11 查询流程实例当前状态 ====================

    @Override
    public ProcessInstanceStatus getInstanceStatus(String instanceRef) {
        String realInstanceId = stripInstancePrefix(instanceRef);
        SysFlowInstance inst = findInstanceByFlowableId(realInstanceId);
        if (inst == null) {
            throw new BizException("TASK-404", "bpm.error.instance.ended.or.not.found");
        }

        ProcessInstanceStatus resp = new ProcessInstanceStatus();
        resp.setProcessInstanceId("PROC-" + inst.getFlowableInstanceId());
        resp.setFlowDefinitionId(inst.getFlowDefinitionId());
        resp.setFlowVersionId(inst.getFlowVersionId());
        resp.setStatus(resolveInstanceStatus(inst));

        // 当前待办节点（并行网关时可能多个）
        for (BizTask task : findActiveTasks(inst.getFlowableInstanceId())) {
            InstanceTaskState state = new InstanceTaskState();
            state.setTaskKey(task.getTaskDefKey());
            state.setTaskName(task.getTaskName());
            state.setAssignee(task.getAssignee());
            state.setAssigneeName(task.getAssignee());
            resp.getCurrentTasks().add(state);
        }

        // 已经走过的节点（含开始事件）
        resp.setCompletedNodeIds(listCompletedNodeIds(inst.getFlowableInstanceId()));
        return resp;
    }

    /**
     * 实例状态：running / completed / rejected
     */
    private String resolveInstanceStatus(SysFlowInstance inst) {
        if (inst.getStatus() != null && inst.getStatus() == SysFlowInstance.STATUS_CANCELLED) {
            return "cancelled";
        }
        if (inst.getStatus() != null && inst.getStatus() == SysFlowInstance.STATUS_FINISHED) {
            return "reject".equals(inst.getResult()) ? "rejected" : "completed";
        }
        return "running";
    }

    /**
     * 已经走过的节点 id（BPMN element id，含开始事件）—— 按进入时间正序
     *
     * <p>读 {@code bpm_ru_activity}：每次离开节点时落 {@code end_time}，
     * 终止 / 撤回时批量置成「已取消」，两种都算走过；跳过（{@code status = 3}）也走过。
     * 同一个节点走了多次只保留一条。
     */
    private List<String> listCompletedNodeIds(String flowableInstanceId) {
        List<BizActivity> activities = bizActivityMapper.selectList(new LambdaQueryWrapper<BizActivity>()
                .eq(BizActivity::getFlowProcInstId, flowableInstanceId)
                // 连线也落在 bpm_ru_activity 里，但「已走节点」不含连线
                .ne(BizActivity::getActivityType, BizActivity.TYPE_SEQUENCE_FLOW)
                .in(BizActivity::getStatus, List.of(BizActivity.STATUS_COMPLETED,
                        BizActivity.STATUS_CANCELLED, BizActivity.STATUS_SKIPPED))
                .orderByAsc(BizActivity::getStartTime));
        Set<String> nodeIds = new LinkedHashSet<>();
        for (BizActivity activity : activities) {
            if (activity.getActivityId() != null) {
                nodeIds.add(activity.getActivityId());
            }
        }
        return new ArrayList<>(nodeIds);
    }

    // ==================== §13.12 查询流程实例详情 ====================

    @Override
    public ProcessInstanceDetail getInstanceDetail(String instanceRef) {
        String realInstanceId = stripInstancePrefix(instanceRef);
        SysFlowInstance inst = findInstanceByFlowableId(realInstanceId);
        if (inst == null) {
            throw new BizException("runtime.process.notfound");
        }
        FlowDefinition def = findDefinitionQuietly(inst.getFlowDefinitionId());
        FlowVersion version = inst.getFlowVersionId() == null
                ? null : versionMapper.selectById(inst.getFlowVersionId());

        ProcessInstanceDetail detail = new ProcessInstanceDetail();
        detail.setProcessInstanceStatus(resolveInstanceStatus(inst));
        detail.setProcessData(buildProcessData(inst, def, version));
        detail.setFormData(buildFormData(inst, def, version));
        detail.setCurrentTask(buildCurrentTasks(inst, def, version));
        // 附件总数：发起 + 各审批节点上传的（不含表单 Upload 字段里的），
        // 前端「附件」页签首屏就用这个数字，不必先调附件列表
        detail.setAttachmentCount(inst.getAttachmentCount() == null ? 0 : inst.getAttachmentCount());
        return detail;
    }

    // ==================== §13.13 查询流程实例节点轨迹 ====================

    @Override
    public ProcessNodeTrace getInstanceNodes(String instanceRef) {
        String realInstanceId = stripInstancePrefix(instanceRef);
        SysFlowInstance inst = findInstanceByFlowableId(realInstanceId);
        if (inst == null) {
            throw new BizException("runtime.process.notfound");
        }
        FlowDefinition def = findDefinitionQuietly(inst.getFlowDefinitionId());
        FlowVersion version = inst.getFlowVersionId() == null
                ? null : versionMapper.selectById(inst.getFlowVersionId());

        ProcessNodeTrace trace = new ProcessNodeTrace();
        trace.setProcessInstanceId("PROC-" + inst.getFlowableInstanceId());
        trace.setProcessName(def != null ? def.getName() : null);
        trace.setProcessVersion(version != null ? version.getVersion() : null);
        trace.setStartBy(inst.getStartBy());
        trace.setStartByName(inst.getStartByName());
        trace.setNodeData(buildNodeData(inst));
        // 转办 / 代办 / 驳回 / 拒绝 / 撤销：这些动作不产生新任务，单独一段给前端展示
        trace.setLogs(buildTaskLogs(inst.getFlowableInstanceId()));
        return trace;
    }

    /**
     * 流转日志：{@code bpm_ru_task_log} 按操作时间正序
     */
    private List<ProcessTaskLog> buildTaskLogs(String flowableInstanceId) {
        List<BizTaskLog> rows = taskLogMapper.selectList(new LambdaQueryWrapper<BizTaskLog>()
                .eq(BizTaskLog::getFlowProcInstId, flowableInstanceId)
                .orderByAsc(BizTaskLog::getCreateTime)
                .orderByAsc(BizTaskLog::getId));

        List<ProcessTaskLog> logs = new ArrayList<>(rows.size());
        for (BizTaskLog row : rows) {
            ProcessTaskLog item = new ProcessTaskLog();
            item.setAction(row.getAction());
            item.setActionName(actionNameOf(row.getAction()));
            item.setTaskName(row.getTaskName());
            item.setFromUser(row.getFromUser());
            item.setToUser(row.getToUser());
            item.setTargetNodeName(row.getTargetNodeName());
            item.setComment(row.getComment());
            item.setCreateTime(row.getCreateTime());
            logs.add(item);
        }
        return logs;
    }

    /**
     * 流转动作 → 展示名（前端不再自己枚举）
     */
    private String actionNameOf(String action) {
        if (action == null) {
            return "";
        }
        return switch (action) {
            case BizTaskLog.ACTION_TRANSFER -> "转办";
            case BizTaskLog.ACTION_DELEGATE -> "代办";
            case BizTaskLog.ACTION_DELEGATE_FINISH -> "代办完成";
            case BizTaskLog.ACTION_RETURN -> "驳回";
            case BizTaskLog.ACTION_REJECT -> "拒绝";
            case BizTaskLog.ACTION_CANCEL -> "撤销";
            default -> action;
        };
    }

    /**
     * 节点轨迹：开始节点 + 各 userTask（按任务创建时间正序）
     *
     * <p>开始节点用实例数据组装 —— 处理人就是发起人，起止时间都是发起时间
     * （开始事件瞬时通过，实例轨迹里那行走完的时间也在毫秒级）。
     * userTask 读 {@code bpm_ru_task}：{@code start_time = create_time}、
     * {@code end_time = complete_time}，还在跑 / 待认领的 end_time 为空。
     * 同时带上 {@code task_status} 与 {@code remark} —— 跳过的任务也有完成时间，
     * 只看 assignee 无法把它和「待认领」区分开。
     *
     * <p>流程被终止 / 撤回时，残留任务会被置成「撤销」并补一个完成时间 ——
     * 这些任务从没被人处理过，轨迹里不展示。
     *
     * <p>服务任务 / 脚本任务这类没有处理人的自动节点也在这里输出（数据来自
     * {@code bpm_ru_activity}），否则「自动跑过什么」在审批记录里完全看不出来。
     */
    private List<ProcessNodeData> buildNodeData(SysFlowInstance inst) {
        List<ProcessNodeData> list = new ArrayList<>();

        // 1. 开始节点：实例数据组装
        BizActivity startActivity = findStartActivity(inst.getFlowableInstanceId());
        Date startTime = inst.getStartTime() != null
                ? inst.getStartTime()
                : (startActivity != null ? startActivity.getStartTime() : null);
        ProcessNodeData start = new ProcessNodeData();
        start.setNodeType(ProcessNodeData.NODE_TYPE_START);
        start.setNodeName(startNodeName(startActivity));
        start.setAssignee(inst.getStartByName());
        start.setStartTime(startTime);
        start.setEndTime(startTime);
        list.add(start);

        // 2. userTask：bpm_ru_task 里这个实例的全部任务
        List<BizTask> tasks = bizTaskMapper.selectList(new LambdaQueryWrapper<BizTask>()
                .eq(BizTask::getFlowProcInstId, inst.getFlowableInstanceId())
                .ne(BizTask::getTaskStatus, BizTask.STATUS_CANCELLED)
                .orderByAsc(BizTask::getCreateTime)
                .orderByAsc(BizTask::getId));
        for (BizTask task : tasks) {
            ProcessNodeData node = new ProcessNodeData();
            node.setNodeType(ProcessNodeData.NODE_TYPE_USER_TASK);
            node.setBizTaskId(task.getId());
            node.setNodeName(task.getTaskName());
            node.setAssignee(task.getAssignee());
            node.setStartTime(task.getCreateTime());
            node.setEndTime(task.getCompleteTime());
            // 备注 / 状态：前端据此显示审批意见，并把「跳过」和「待认领」区分开
            node.setRemark(task.getRemark());
            node.setTaskStatus(task.getTaskStatus());
            // 驳回 / 拒绝在 task_status 上都是 3，颜色靠 approve_result 区分
            node.setApproveResult(task.getApproveResult());
            list.add(node);
        }

        // 3. 自动执行的节点（服务任务 / 脚本任务 / 调用子流程 …）：
        //    没有 bpm_ru_task，执行轨迹只在 bpm_ru_activity 里，处理人为空 —— 前端按「自动执行」展示
        List<BizActivity> autos = bizActivityMapper.selectList(new LambdaQueryWrapper<BizActivity>()
                .eq(BizActivity::getFlowProcInstId, inst.getFlowableInstanceId())
                .in(BizActivity::getActivityType, BizActivity.AUTO_TYPES)
                .ne(BizActivity::getStatus, BizActivity.STATUS_CANCELLED)
                .orderByAsc(BizActivity::getStartTime)
                .orderByAsc(BizActivity::getId));
        for (BizActivity activity : autos) {
            ProcessNodeData node = new ProcessNodeData();
            // nodeType 直接用 BPMN 类型（serviceTask / scriptTask …）：
            // 前端把「不是 startEvent / userTask」的一律当自动节点
            node.setNodeType(activity.getActivityType());
            node.setNodeName(activity.getActivityName());
            node.setStartTime(activity.getStartTime());
            node.setEndTime(activity.getEndTime());
            // 执行上下文：进入时的变量快照 + 执行后变化的变量（敏感键已掩码）
            node.setContext(parseContextJson(activity.getContextJson()));
            list.add(node);
        }

        // 4. 按进入时间排：节点轨迹是时间轴，自动节点会夹在两个 userTask 中间
        list.sort(Comparator.comparing(ProcessNodeData::getStartTime,
                Comparator.nullsLast(Comparator.naturalOrder())));
        return list;
    }

    /**
     * {@code bpm_ru_activity.context_json} → Map
     *
     * <p>坏数据 / 空值返回 null，不影响节点轨迹本身。
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> parseContextJson(String contextJson) {
        if (contextJson == null || contextJson.isBlank()) {
            return null;
        }
        try {
            Map<String, Object> context = objectMapper.readValue(contextJson, Map.class);
            return context == null || context.isEmpty() ? null : context;
        } catch (Exception e) {
            log.warn("解析节点执行上下文失败", e);
            return null;
        }
    }

    // ==================== §13.14 查询流程图渲染数据 ====================

    @Override
    public ProcessDiagram getInstanceDiagram(String instanceRef) {
        String realInstanceId = stripInstancePrefix(instanceRef);
        SysFlowInstance inst = findInstanceByFlowableId(realInstanceId);
        if (inst == null) {
            throw new BizException("runtime.process.notfound");
        }
        FlowDefinition def = findDefinitionQuietly(inst.getFlowDefinitionId());
        FlowVersion version = inst.getFlowVersionId() == null
                ? null : versionMapper.selectById(inst.getFlowVersionId());

        ProcessDiagram diagram = new ProcessDiagram();
        diagram.setProcessInstanceId("PROC-" + inst.getFlowableInstanceId());
        diagram.setProcessId(version != null ? version.getFlowableProcessDefId() : null);
        diagram.setProcessDefKey(def != null ? def.getFlowKey() : null);
        diagram.setProcessName(def != null ? def.getName() : null);
        diagram.setProcessVersion(version != null ? version.getVersion() : null);
        diagram.setStartBy(inst.getStartBy());
        diagram.setStartByName(inst.getStartByName());

        // 图形数据：实例发起时那个版本的 XML（重新部署不会改老实例的流程图）
        ProcessDiagramData graph = new ProcessDiagramData();
        graph.setBpmnXml(version != null ? version.getBpmnXml() : null);
        diagram.setProcessData(graph);

        // 节点状态：实例的全部 activity（事件 / 网关 / 服务任务 / 用户任务都在这张表里）
        diagram.setActivityData(buildActivityData(inst));
        return diagram;
    }

    /**
     * 流程图状态数据 —— 直接摊开 {@code bpm_ru_activity} 的行
     *
     * <p>这张表是引擎事件（{@code ACTIVITY_STARTED} / {@code COMPLETED} / {@code CANCELLED}）驱动的，
     * 实例里出现过的每个元素都有一行，所以流程图能按节点状态上色，不用再解析 BPMN。
     *
     * <p>同一节点可能多行（会签每人一行、驳回后重走一次一行），这里不合并 ——
     * 前端按 {@code actId} 分组，取「有进行中就标进行中，否则取最后一行」即可。
     *
     * <p>开始事件的处理人是发起人（引擎事件上不带 assignee），
     * 它瞬时通过，{@code end_time} 与 {@code start_time} 相同。
     */
    private List<ProcessActivityData> buildActivityData(SysFlowInstance inst) {
        List<BizActivity> rows = bizActivityMapper.selectList(new LambdaQueryWrapper<BizActivity>()
                .eq(BizActivity::getFlowProcInstId, inst.getFlowableInstanceId())
                .orderByAsc(BizActivity::getStartTime)
                .orderByAsc(BizActivity::getId));

        // 会签：引擎在 MI 汇总时对子执行派发的是 ACTIVITY_CANCELLED（任务其实都通过了），
        // 轨迹行会被写成「已取消」。按 bpm_ru_task 的最终状态纠正，读的时候统一处理，
        // 升级前的历史数据也能正常上色。flowTaskId → 任务
        Map<String, BizTask> tasks = new HashMap<>();
        bizTaskMapper.selectList(new LambdaQueryWrapper<BizTask>()
                        .eq(BizTask::getFlowProcInstId, inst.getFlowableInstanceId()))
                .forEach(task -> tasks.put(task.getFlowTaskId(), task));

        List<ProcessActivityData> list = new ArrayList<>(rows.size());
        for (BizActivity row : rows) {
            ProcessActivityData act = new ProcessActivityData();
            act.setActId(row.getActivityId());
            act.setActivityId(row.getActivityId());
            act.setActType(row.getActivityType());
            act.setActName(row.getActivityName());
            act.setAssignee(activityAssignee(row, inst));
            act.setStartTime(row.getStartTime());
            act.setEndTime(activityEndTime(row));
            BizTask task = tasks.get(row.getTaskId());
            Integer status = activityStatus(row, task);
            act.setStatus(status);
            // 拒绝时 bpm_ru_activity.action 没写（没走引擎的 TASK_COMPLETED），
            // 按纠正后的状态补一个，前端 / 调用方不用再猜
            act.setAction(row.getAction() != null ? row.getAction()
                    : (status != null && status == BizActivity.STATUS_REJECTED ? "reject" : null));
            list.add(act);
        }
        return list;
    }

    /**
     * 轨迹行状态 —— userTask 以 {@code bpm_ru_task} 的最终状态为准
     *
     * <p>会签 / 并行时引擎只对 MI 根执行派发一次结束事件，子执行收到的是
     * {@code ACTIVITY_CANCELLED}，明明每个人都点了通过，轨迹行却是「已取消」，
     * 流程图上的会签节点就会一直不上色。任务状态是准的（{@code bpm_ru_task}），
     * 用它纠正一份，接口输出与真实结果一致。
     *
     * <p>待认领 / 处理中的任务不纠正 —— 那本来就是进行中。
     *
     * <p>「拒绝」与「驳回」都是 {@code bpm_ru_task.status = 3}，但语义不同：拒绝是整单结束，
     * 轨迹行输出 {@link BizActivity#STATUS_REJECTED}（前端画红色）；驳回是退回历史节点，
     * 那个节点之后还会重走，仍按已完成上绿色。
     */
    private Integer activityStatus(BizActivity row, BizTask task) {
        if (task == null || task.getTaskStatus() == null
                || !BizActivity.TYPE_USER_TASK.equals(row.getActivityType())) {
            return row.getStatus();
        }
        return switch (task.getTaskStatus()) {
            case BizTask.STATUS_COMPLETED -> BizActivity.STATUS_COMPLETED;
            case BizTask.STATUS_REJECTED -> "reject".equals(task.getApproveResult())
                    ? BizActivity.STATUS_REJECTED : BizActivity.STATUS_COMPLETED;
            case BizTask.STATUS_SKIPPED -> BizActivity.STATUS_SKIPPED;
            case BizTask.STATUS_CANCELLED, BizTask.STATUS_TERMINATED -> BizActivity.STATUS_CANCELLED;
            default -> row.getStatus();
        };
    }

    /**
     * 轨迹行的处理人：userTask 用引擎回填的 assignee；开始事件没有 assignee，用发起人
     */
    private String activityAssignee(BizActivity row, SysFlowInstance inst) {
        if (row.getAssignee() != null && !row.getAssignee().isBlank()) {
            return row.getAssignee();
        }
        return BizActivity.TYPE_START_EVENT.equals(row.getActivityType()) ? inst.getStartByName() : null;
    }

    /**
     * 轨迹行的离开时间：开始事件瞬时通过，没有 end_time 时用进入时间
     */
    private Date activityEndTime(BizActivity row) {
        if (row.getEndTime() != null) {
            return row.getEndTime();
        }
        return BizActivity.TYPE_START_EVENT.equals(row.getActivityType()) ? row.getStartTime() : null;
    }

    // ==================== §13.15 查询流程实例的全部附件 ====================

    @Override
    public ProcessAttachments getInstanceAttachments(String instanceRef) {
        String realInstanceId = stripInstancePrefix(instanceRef);
        SysFlowInstance inst = findInstanceByFlowableId(realInstanceId);
        if (inst == null) {
            throw new BizException("runtime.process.notfound");
        }
        FlowDefinition def = findDefinitionQuietly(inst.getFlowDefinitionId());
        FlowVersion version = inst.getFlowVersionId() == null
                ? null : versionMapper.selectById(inst.getFlowVersionId());

        // 附件 id → 归属任务（null 表示发起节点）。LinkedHashMap 的顺序就是
        // 「发起 → 各审批节点」的推进顺序，输出时按这个顺序平铺。
        Map<Long, BizTask> ownerByFileId = new LinkedHashMap<>();
        for (Long fileId : parseIds(inst.getStartAttachmentIds())) {
            ownerByFileId.putIfAbsent(fileId, null);
        }
        List<BizTask> tasks = bizTaskMapper.selectList(new LambdaQueryWrapper<BizTask>()
                .eq(BizTask::getFlowProcInstId, inst.getFlowableInstanceId())
                .ne(BizTask::getTaskStatus, BizTask.STATUS_CANCELLED)
                .orderByAsc(BizTask::getCreateTime)
                .orderByAsc(BizTask::getId));
        for (BizTask task : tasks) {
            for (Long fileId : parseIds(task.getAttachmentIds())) {
                ownerByFileId.putIfAbsent(fileId, task);
            }
        }

        Map<Long, SysFile> fileById = new HashMap<>();
        if (!ownerByFileId.isEmpty()) {
            for (SysFile file : fileService.listByIds(ownerByFileId.keySet())) {
                fileById.put(file.getId(), file);
            }
        }

        ProcessAttachments resp = new ProcessAttachments();
        resp.setProcessInstanceId("PROC-" + inst.getFlowableInstanceId());
        resp.setProcessName(def != null ? def.getName() : null);
        resp.setProcessVersion(version != null ? version.getVersion() : null);
        resp.setStartBy(inst.getStartBy());
        resp.setStartByName(inst.getStartByName());

        String startNodeLabel = startNodeName(findStartActivity(inst.getFlowableInstanceId()));
        for (Map.Entry<Long, BizTask> entry : ownerByFileId.entrySet()) {
            SysFile file = fileById.get(entry.getKey());
            if (file == null) {
                // 元数据被清理 / 数据不一致：跳过这条，不让整个列表失败
                log.warn("流程实例 {} 的附件 {} 不存在，已跳过",
                        inst.getFlowableInstanceId(), entry.getKey());
                continue;
            }
            BizTask task = entry.getValue();
            ProcessAttachmentData item = new ProcessAttachmentData();
            item.setId("ATT-" + file.getId());
            item.setName(file.getOriginalName());
            item.setSize(file.getSize());
            item.setCategory(task == null
                    ? ProcessAttachmentData.CATEGORY_START
                    : ProcessAttachmentData.CATEGORY_APPROVAL);
            item.setUploaderId(file.getUploaderId());
            item.setUploaderName(file.getUploaderName());
            item.setNodeId(task == null ? "" : emptyIfNull(task.getTaskDefKey()));
            item.setNodeName(task == null ? startNodeLabel : task.getTaskName());
            item.setUploadedAt(file.getCreateTime());
            resp.getAttachementData().add(item);
        }
        return resp;
    }

    private String emptyIfNull(String value) {
        return value == null ? "" : value;
    }

    /**
     * 查流程定义 —— 定义被删过也不让详情接口整体失败，抬头流程名留空即可
     */
    private FlowDefinition findDefinitionQuietly(Long definitionId) {
        if (definitionId == null) {
            return null;
        }
        try {
            return definitionService.getDefinition(definitionId);
        } catch (Exception e) {
            log.debug("流程定义不存在: {}", definitionId, e);
            return null;
        }
    }

    /**
     * 流程抬头：实例 id / 流程名 / 版本号 / 发起人
     */
    private ProcessData buildProcessData(SysFlowInstance inst, FlowDefinition def, FlowVersion version) {
        ProcessData data = new ProcessData();
        data.setProcessInstanceId("PROC-" + inst.getFlowableInstanceId());
        data.setProcessName(def != null ? def.getName() : null);
        data.setProcessVersion(version != null ? version.getVersion() : null);
        data.setStartBy(inst.getStartBy());
        data.setStartByName(inst.getStartByName());
        return data;
    }

    /**
     * 时间线上的节点表单：发起节点 + 已处理的审批节点（按创建时间正序）
     *
     * <p>发起节点直接用实例自己的数据组装（发起人 / 发起时间 / 发起时变量 / 版本初始表单），
     * 不解析 BPMN；节点 id / 名称优先用 {@code bpm_ru_activity} 里记的那次开始事件。
     * 审批节点的表单 / 变量直接读 {@code bpm_ru_task} —— {@code form_key} 在任务创建时落库、
     * {@code variables} 在审批提交时落库。当前还在跑的任务不在这个列表里（看 {@code currentTask}）。
     */
    private List<ProcessFormData> buildFormData(SysFlowInstance inst, FlowDefinition def,
                                                FlowVersion version) {
        List<ProcessFormData> list = new ArrayList<>();
        Long flowId = def != null ? def.getId() : inst.getFlowDefinitionId();
        Long versionId = version != null ? version.getId() : inst.getFlowVersionId();

        // 1. 发起节点：实例数据组装
        BizActivity startActivity = findStartActivity(inst.getFlowableInstanceId());
        ProcessFormData start = new ProcessFormData();
        start.setNodeType(ProcessFormData.NODE_TYPE_START);
        start.setNodeId(startActivity != null && startActivity.getActivityId() != null
                ? startActivity.getActivityId() : NODE_START_ID);
        start.setNodeName(startNodeName(startActivity));
        // 发起节点没有任务，处理人就是发起人（与节点轨迹 13.13 口径一致）
        start.setAssignee(inst.getStartByName());
        SysForm startForm = resolveStartForm(def, version);
        start.setFormSchema(startForm != null ? startForm.getFormSchema() : null);
        // 发起时提交的变量：实例镜像上那份（发起时整份写入，后续节点提交增量合并进来）。
        // 只取 start_ 前缀的，去掉前缀再返回 —— 前端看到的还是发起表单的原始字段名
        start.setVariables(VariablePrefixes.startVariables(parseVariables(inst.getVariables())));
        list.add(start);

        // 2. 已处理（完成 / 驳回）的审批节点
        List<BizTask> done = bizTaskMapper.selectList(new LambdaQueryWrapper<BizTask>()
                .eq(BizTask::getFlowProcInstId, inst.getFlowableInstanceId())
                .notIn(BizTask::getTaskStatus, List.of(BizTask.STATUS_PENDING, BizTask.STATUS_PROCESSING))
                .orderByAsc(BizTask::getCreateTime));
        for (BizTask task : done) {
            ProcessFormData node = new ProcessFormData();
            node.setNodeType(ProcessFormData.NODE_TYPE_APPROVAL);
            node.setNodeName(task.getTaskName());
            node.setNodeId(task.getTaskDefKey());
            // 会签 / 并行时同一节点有多条，taskId 才是唯一键；处理人用于标题行展示
            node.setBizTaskId(task.getId());
            node.setAssignee(task.getAssignee());
            // 处理结果：节点信息 / 审批记录的标签颜色按它区分（通过绿、驳回黄、拒绝红）
            node.setApproveResult(task.getApproveResult());
            // 备注：驳回 / 拒绝不走 complete，意见只在这里（variables 里没有 comment）
            node.setRemark(task.getRemark());
            node.setFormSchema(lookupFormSchema(flowId, versionId, resolveFormKey(task, inst)));
            // 快照里是 {节点id}_{字段名}，去掉本节点前缀再返回
            node.setVariables(VariablePrefixes.activityVariables(
                    parseVariables(task.getVariables()), task.getTaskDefKey()));
            list.add(node);
        }
        return list;
    }

    /**
     * 实例上的开始事件轨迹行（{@code bpm_ru_activity.activity_type = 'startEvent'}）
     *
     * <p>没有这行（进程轨迹启用前发起的老实例）返回 null，调用方用占位值兜底。
     */
    private BizActivity findStartActivity(String flowableInstanceId) {
        if (flowableInstanceId == null) {
            return null;
        }
        return bizActivityMapper.selectOne(new LambdaQueryWrapper<BizActivity>()
                .eq(BizActivity::getFlowProcInstId, flowableInstanceId)
                .eq(BizActivity::getActivityType, BizActivity.TYPE_START_EVENT)
                .orderByAsc(BizActivity::getStartTime)
                .last("LIMIT 1"));
    }

    /**
     * 发起节点名称：优先用开始事件上配的名字，没有就「发起申请」
     */
    private String startNodeName(BizActivity startActivity) {
        if (startActivity == null) {
            return "发起申请";
        }
        String name = startActivity.getActivityName();
        // 轨迹落库时 XML 没写 name 会用 activityId 顶，这种当没有
        if (name == null || name.isBlank() || name.equals(startActivity.getActivityId())) {
            return "发起申请";
        }
        return name;
    }

    /**
     * 当前待办任务：并行分支 / 会签时一个实例上多个；流程已结束为空列表
     */
    private List<ProcessCurrentTask> buildCurrentTasks(SysFlowInstance inst, FlowDefinition def,
                                                       FlowVersion version) {
        List<ProcessCurrentTask> list = new ArrayList<>();
        Long flowId = def != null ? def.getId() : inst.getFlowDefinitionId();
        Long versionId = version != null ? version.getId() : inst.getFlowVersionId();

        for (BizTask task : findActiveTasks(inst.getFlowableInstanceId())) {
            ProcessCurrentTask item = new ProcessCurrentTask();
            item.setTaskId("TASK-" + task.getFlowTaskId());
            item.setTaskAssignee(task.getAssignee());
            // 代办中：任务挂的是被委派人，owner 才是原处理人
            Task flowTask = findFlowTask(task.getFlowTaskId());
            boolean delegated = flowTask != null && flowTask.getDelegationState() == DelegationState.PENDING;
            item.setDelegated(delegated);
            item.setTaskOwner(flowTask != null ? flowTask.getOwner() : null);
            item.setFormSchema(lookupFormSchema(flowId, versionId, resolveFormKey(task, inst)));
            // 按钮配置以节点上的扩展元素为准（bpm_ru_task 里存了部署时的原始配置）；
            // 代办中只留「办理完成（交回）」
            item.setOperations(delegated ? delegatedOperations() : resolveOperations(task, inst));
            list.add(item);
        }
        return list;
    }

    /**
     * 版本的启动表单 —— 就是版本上配的初始表单（{@code bpm_flow_version.initial_form_id}）
     *
     * <p>初始表单被删 / 挂到别的版本下时当作没配（与 §13.2 行为一致）。
     * 不再回查 BPMN 起始事件的 formKey。
     */
    private SysForm resolveStartForm(FlowDefinition def, FlowVersion version) {
        if (def == null || version == null || version.getInitialFormId() == null) {
            return null;
        }
        SysForm initial = formMapper.selectById(version.getInitialFormId());
        if (initial != null
                && version.getId().equals(initial.getVersionId())
                && def.getId().equals(initial.getFlowId())) {
            return initial;
        }
        return null;
    }

    /**
     * {@code bpm_ru_task.operations}（JSON 数组字符串，存的是节点扩展元素里的原始配置）→ Operation 列表
     */
    private List<Operation> parseOperations(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<Operation>>() {
            });
        } catch (Exception e) {
            log.warn("解析任务操作配置失败: {}", json, e);
            return new ArrayList<>();
        }
    }

    /**
     * {@code bpm_ru_task.variables}（JSON 字符串）→ Map
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> parseVariables(String json) {
        if (json == null || json.isBlank()) {
            return new HashMap<>();
        }
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            log.warn("解析任务变量快照失败: {}", json, e);
            return new HashMap<>();
        }
    }

    /**
     * 变量 Map → JSON（写 {@code bpm_ru_flow_instance.variables}）；没有变量写 null，不占存储
     */
    private String toVariablesJson(Map<String, Object> variables) {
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
     * 附件 id 去 null / 去重后的规范列表
     *
     * <p>落库（JSON 数组）和计数（attachment_count）都基于这一份，
     * 免得数组里存了 3 个 id、计数却是 4。
     */
    private List<Long> normalizeIds(List<Long> ids) {
        if (ids == null) {
            return List.of();
        }
        return ids.stream().filter(Objects::nonNull).distinct().toList();
    }

    /**
     * 附件 id 列表 → JSON 数组（写 {@code start_attachment_ids} / {@code bpm_ru_task.attachment_ids}）；
     * 空列表写 null，不占存储
     */
    private String toIdsJson(List<Long> ids) {
        List<Long> distinct = normalizeIds(ids);
        if (distinct.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(distinct);
        } catch (Exception e) {
            log.warn("附件 id 序列化失败", e);
            return null;
        }
    }

    /**
     * JSON 数组 → 附件 id 列表；脏数据当作没有，不让详情接口整体失败
     */
    private List<Long> parseIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<Long> ids = objectMapper.readValue(json, new TypeReference<List<Long>>() {
            });
            return ids == null ? List.of() : ids.stream().filter(Objects::nonNull).toList();
        } catch (Exception e) {
            log.warn("附件 id 反序列化失败，按空处理: {}", json, e);
            return List.of();
        }
    }

    /**
     * 补业务单据 key —— 首个节点的事件早于实例镜像落库，那会儿读不到变量
     *
     * <p>只补还空着的行，不会覆盖已经写好的值。
     */
    private void backfillBusinessKey(String flowableInstanceId, Map<String, Object> variables) {
        String businessKey = pickVariable(variables, BUSINESS_KEY_NAMES);
        String businessType = pickVariable(variables, BUSINESS_TYPE_NAMES);
        if (businessKey == null && businessType == null) {
            return;
        }
        bizTaskMapper.update(null, new LambdaUpdateWrapper<BizTask>()
                .eq(BizTask::getFlowProcInstId, flowableInstanceId)
                .isNull(BizTask::getBusinessKey)
                .set(BizTask::getBusinessKey, businessKey)
                .set(BizTask::getBusinessType, businessType));
        bizActivityMapper.update(null, new LambdaUpdateWrapper<BizActivity>()
                .eq(BizActivity::getFlowProcInstId, flowableInstanceId)
                .isNull(BizActivity::getBusinessKey)
                .set(BizActivity::getBusinessKey, businessKey)
                .set(BizActivity::getBusinessType, businessType));
    }

    /**
     * 从变量里按候选名字取第一个非空值
     */
    private String pickVariable(Map<String, Object> variables, String... names) {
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

    private BizTask findBizTaskByFlowTaskId(String flowableTaskId) {
        if (flowableTaskId == null) {
            return null;
        }
        return bizTaskMapper.selectOne(new LambdaQueryWrapper<BizTask>()
                .eq(BizTask::getFlowTaskId, flowableTaskId)
                .last("LIMIT 1"));
    }

    private SysFlowInstance findInstanceByFlowableId(String flowableInstanceId) {
        return instanceMapper.selectOne(new LambdaQueryWrapper<SysFlowInstance>()
                .eq(SysFlowInstance::getFlowableInstanceId, flowableInstanceId)
                .last("LIMIT 1"));
    }

    /**
     * "TASK-2001" → "2001"；已是裸 ID 直接返回
     */
    private String stripTaskPrefix(String taskRef) {
        if (taskRef == null) {
            throw new BizException("runtime.task.notfound");
        }
        String s = taskRef;
        if (s.startsWith("TASK-")) {
            s = s.substring("TASK-".length());
        }
        if (s.isEmpty()) {
            throw new BizException("runtime.task.notfound");
        }
        return s;
    }

    /**
     * 变量 / 扩展属性里的字符串取值（非字符串一律当没有）
     */
    private String stringValue(Object value) {
        return value instanceof String s ? s : null;
    }

    /**
     * "PROC-1000" → "1000"；已是裸 ID 直接返回
     */
    private String stripInstancePrefix(String instanceRef) {
        if (instanceRef == null) {
            throw new BizException("runtime.process.notask");
        }
        String s = instanceRef;
        if (s.startsWith("PROC-")) {
            s = s.substring("PROC-".length());
        }
        if (s.isEmpty()) {
            throw new BizException("runtime.process.notask");
        }
        return s;
    }
}