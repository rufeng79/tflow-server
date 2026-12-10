package com.tflow.app.bpm.server.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.tflow.app.bpm.server.entity.BizActivity;
import com.tflow.app.bpm.server.entity.FlowDefinition;
import com.tflow.app.bpm.server.entity.FlowVersion;
import com.tflow.app.bpm.server.entity.SysFlowInstance;
import com.tflow.app.bpm.server.mapper.sharding.BizActivityMapper;
import com.tflow.app.bpm.server.mapper.normal.FlowDefinitionMapper;
import com.tflow.app.bpm.server.mapper.normal.FlowVersionMapper;
import com.tflow.app.bpm.server.mapper.sharding.SysFlowInstanceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.delegate.event.FlowableActivityEvent;
import org.flowable.engine.delegate.event.FlowableSequenceFlowTakenEvent;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 把 Flowable 的 activity 事件落成 {@code bpm_ru_activity}（流程轨迹）。
 *
 * <p>由 {@link BizActivityEventListener} 驱动：
 * <ul>
 *   <li>{@code ACTIVITY_STARTED} → 插一行（进行中）</li>
 *   <li>{@code ACTIVITY_COMPLETED} → 补结束时间、耗时，状态改已完成</li>
 *   <li>{@code ACTIVITY_CANCELLED} → 状态改已取消</li>
 *   <li>{@code SEQUENCEFLOW_TAKEN} → 插一行连线轨迹（进入即完成）</li>
 *   <li>流程结束 / 终止 → 把还开着的行收尾</li>
 * </ul>
 *
 * <p>任务相关的补充（taskId、bpm_ru_task.id、处理人、审批动作）由 {@link BizTaskWriter}
 * 在任务事件里回填，事件顺序是 {@code ACTIVITY_STARTED → TASK_CREATED}、
 * {@code TASK_COMPLETED → ACTIVITY_COMPLETED}，回填的永远是「这一行正在进行中」的那条。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class BizActivityWriter {

    /**
     * 业务单据 key 在流程变量里的可能名字
     */
    private static final String[] BUSINESS_KEY_NAMES = {"businessKey", "business_key", "bizKey"};

    /**
     * 业务类型在流程变量里的可能名字
     */
    private static final String[] BUSINESS_TYPE_NAMES = {"businessType", "business_type", "bizType"};

    /**
     * 变量名里带这些片段的按敏感字段处理 —— 值不落库，只留掩码
     */
    private static final String[] SENSITIVE_KEY_PARTS = {
            "password", "passwd", "pwd", "secret", "token", "authorization", "credential", "privatekey"
    };

    /** 单个变量值的最大长度，超出截断（一个附件 base64 就能把行撑爆） */
    private static final int MAX_VALUE_LENGTH = 2000;

    /** 整份 context 的最大长度 */
    private static final int MAX_CONTEXT_LENGTH = 16000;

    /** 超长时把每个值再压到这么长 */
    private static final int COMPACT_VALUE_LENGTH = 200;

    private static final String MASK = "******";

    private final BizActivityMapper activityMapper;
    private final FlowVersionMapper versionMapper;
    private final FlowDefinitionMapper definitionMapper;
    private final SysFlowInstanceMapper instanceMapper;
    private final ObjectMapper objectMapper;

    /**
     * 引擎运行时服务 —— 用 {@link ObjectProvider} 延迟取，直接注入会在引擎配置阶段形成循环
     * （监听器 → writer → runtimeService → engineConfiguration → 监听器）。
     */
    private final ObjectProvider<RuntimeService> runtimeServiceProvider;

    /**
     * procDefId → flowKey 缓存。流程定义发布后不可变，这个缓存不会脏。
     */
    private final Map<String, String> flowKeyCache = new ConcurrentHashMap<>();

    /**
     * 进入节点 —— 插一行
     */
    public void onActivityStarted(FlowableActivityEvent event) {
        String procInstId = event.getProcessInstanceId();
        String activityId = event.getActivityId();
        if (procInstId == null || activityId == null) {
            // 引擎级的全局事件没有流程实例，不要
            return;
        }

        BizActivity row = new BizActivity();
        row.setFlowProcInstId(procInstId);
        row.setFlowDefId(event.getProcessDefinitionId());
        row.setFlowDefKey(resolveFlowKey(event.getProcessDefinitionId()));
        row.setActivityId(activityId);
        row.setActivityName(event.getActivityName() != null ? event.getActivityName() : activityId);
        row.setActivityType(event.getActivityType());
        row.setExecutionId(event.getExecutionId());
        row.setVisitNo(nextVisitNo(procInstId, activityId));
        row.setMiIndex(runningCount(procInstId, activityId));
        row.setStatus(BizActivity.STATUS_RUNNING);
        row.setStartTime(new Date());

        Map<String, Object> variables = instanceVariables(procInstId);
        row.setBusinessKey(pickString(variables, BUSINESS_KEY_NAMES));
        row.setBusinessType(pickString(variables, BUSINESS_TYPE_NAMES));

        // 自动节点（服务任务 / 脚本任务 …）：把进入时的变量快照留下来，
        // 离开节点时再补「执行后变化的变量」。userTask 不记 —— 那边有 bpm_ru_task.variables
        if (BizActivity.isAutoType(row.getActivityType())) {
            Map<String, Object> input = sanitize(executionVariables(row.getExecutionId()));
            row.setContextJson(input.isEmpty() ? null : buildContextJson(input, null));
        }

        activityMapper.insert(row);
    }

    /**
     * 走了一条连线 —— 插一行（连线瞬时通过，进入即完成）
     *
     * <p>连线不是 FlowNode，引擎不为它派发 {@code ACTIVITY_STARTED}，
     * 只有 {@code SEQUENCEFLOW_TAKEN}；事件里也不带 name，{@code activity_name} 用连线 id 顶。
     * <p>循环 / 驳回重走同一条线时 {@code visit_no} 递增，前端能按顺序还原路径。
     */
    public void onSequenceFlowTaken(FlowableSequenceFlowTakenEvent event) {
        String procInstId = event.getProcessInstanceId();
        String flowId = event.getId();
        if (procInstId == null || flowId == null) {
            return;
        }

        Date now = new Date();
        BizActivity row = new BizActivity();
        row.setFlowProcInstId(procInstId);
        row.setFlowDefId(event.getProcessDefinitionId());
        row.setFlowDefKey(resolveFlowKey(event.getProcessDefinitionId()));
        row.setActivityId(flowId);
        row.setActivityName(flowId);
        row.setActivityType(BizActivity.TYPE_SEQUENCE_FLOW);
        row.setExecutionId(event.getExecutionId());
        row.setVisitNo(nextVisitNo(procInstId, flowId));
        row.setMiIndex(0);
        row.setStatus(BizActivity.STATUS_COMPLETED);
        row.setStartTime(now);
        row.setEndTime(now);
        row.setDurationMs(0L);

        Map<String, Object> variables = instanceVariables(procInstId);
        row.setBusinessKey(pickString(variables, BUSINESS_KEY_NAMES));
        row.setBusinessType(pickString(variables, BUSINESS_TYPE_NAMES));

        activityMapper.insert(row);
    }

    /**
     * 离开节点 —— 补结束时间和耗时
     *
     * <p>「跳过」不走 {@code status} 参数：任务完成前 {@code BizTaskWriter} 已经把
     * {@code action=skip} 回填到这一行，这里按动作改写成跳过，否则会被「已完成」覆盖。
     */
    public void onActivityFinished(FlowableActivityEvent event, int status) {
        BizActivity row = running(event.getProcessInstanceId(), event.getActivityId(), event.getExecutionId());
        if (row == null) {
            return;
        }
        Date end = new Date();
        row.setStatus(CandidateAssigneeResolver.SKIP_ACTION.equals(row.getAction())
                ? BizActivity.STATUS_SKIPPED
                : status);
        row.setEndTime(end);
        row.setDurationMs(row.getStartTime() == null ? null : end.getTime() - row.getStartTime().getTime());
        // 自动节点：拿执行后的变量和进入时的快照比，变化的那些就是这次执行产生的 output
        if (BizActivity.isAutoType(row.getActivityType())) {
            row.setContextJson(withOutput(row.getContextJson(), row.getExecutionId()));
        }
        activityMapper.updateById(row);
    }

    /**
     * 流程结束 / 取消 —— 把仍然「进行中」的节点收尾（正常走完时一般为空）
     */
    public void closeRemaining(String processInstanceId, int status) {
        if (processInstanceId == null) {
            return;
        }
        BizActivity patch = new BizActivity();
        patch.setStatus(status);
        patch.setEndTime(new Date());
        activityMapper.update(patch, new LambdaUpdateWrapper<BizActivity>()
                .eq(BizActivity::getFlowProcInstId, processInstanceId)
                .eq(BizActivity::getStatus, BizActivity.STATUS_RUNNING));
    }

    /**
     * 任务生成 —— 把任务身份补到当前这一行 activity 上
     *
     * @param bizTaskId {@code bpm_ru_task.id}
     */
    public void linkTask(String processInstanceId, String activityId, String executionId,
                         String taskId, Long bizTaskId, String assignee) {
        BizActivity row = running(processInstanceId, activityId, executionId);
        if (row == null) {
            return;
        }
        row.setTaskId(taskId);
        row.setBizTaskId(bizTaskId);
        row.setAssignee(assignee);
        activityMapper.updateById(row);
    }

    /**
     * 任务处理完成 —— 按 Flowable 的 {@code task_id} 精确定位轨迹行
     *
     * <p>会签时同一个 {@code activity_id} 并行多行（每人一行），按 activityId 找
     * 「最近一行」会把后处理的人的结果写到前一个人身上（实测会签两个人的
     * {@code action} 会落到同一行）。{@code task_id} 唯一，不会错位。
     *
     * <p>状态由动作决定：{@code skip} 记「跳过」，其余记「已完成」。
     */
    public void finishTask(String taskId, String action) {
        if (taskId == null) {
            return;
        }
        BizActivity row = activityMapper.selectOne(new LambdaQueryWrapper<BizActivity>()
                .eq(BizActivity::getTaskId, taskId)
                .orderByDesc(BizActivity::getId)
                .last("LIMIT 1"));
        if (row == null) {
            return;
        }
        Date end = new Date();
        row.setStatus(CandidateAssigneeResolver.SKIP_ACTION.equals(action)
                ? BizActivity.STATUS_SKIPPED
                : BizActivity.STATUS_COMPLETED);
        if (action != null) {
            row.setAction(action);
        }
        row.setEndTime(end);
        row.setDurationMs(row.getStartTime() == null ? null : end.getTime() - row.getStartTime().getTime());
        activityMapper.updateById(row);
    }

    /**
     * 当前进行中的那一行 —— 有 executionId 时按它精确匹配
     *
     * <p>会签的并行实例各自一个 executionId，插行时记的就是它；只按 activityId
     * 取「最近一行」会把并行实例互相写串。命中不到这个 execution 时才退回
     * 「最近一行」，避免老数据 / 引擎换了执行 id 时轨迹中断。
     *
     * <p>这个 execution 的行已经收尾（不再是进行中）时返回 null —— 调用方不必再处理，
     * 否则会被后到的 {@code ACTIVITY_CANCELLED}（会签汇总时引擎对子执行派发的）
     * 把「已完成」改回「已取消」。
     */
    private BizActivity running(String processInstanceId, String activityId, String executionId) {
        if (processInstanceId == null || activityId == null) {
            return null;
        }
        if (executionId != null && !executionId.isBlank()) {
            BizActivity matched = activityMapper.selectOne(new LambdaQueryWrapper<BizActivity>()
                    .eq(BizActivity::getFlowProcInstId, processInstanceId)
                    .eq(BizActivity::getActivityId, activityId)
                    .eq(BizActivity::getExecutionId, executionId)
                    .orderByDesc(BizActivity::getId)
                    .last("LIMIT 1"));
            if (matched != null) {
                return BizActivity.STATUS_RUNNING == matched.getStatus() ? matched : null;
            }
        }
        return latestRunning(processInstanceId, activityId);
    }

    /**
     * 当前正在进行中的那一行（同一节点并行会签时取最近插入的）
     */
    private BizActivity latestRunning(String processInstanceId, String activityId) {
        if (processInstanceId == null || activityId == null) {
            return null;
        }
        return activityMapper.selectOne(new LambdaQueryWrapper<BizActivity>()
                .eq(BizActivity::getFlowProcInstId, processInstanceId)
                .eq(BizActivity::getActivityId, activityId)
                .eq(BizActivity::getStatus, BizActivity.STATUS_RUNNING)
                .orderByDesc(BizActivity::getId)
                .last("LIMIT 1"));
    }

    /**
     * 这个节点在本实例里第几次进入（驳回 / 退回重走会大于 1）
     */
    private int nextVisitNo(String processInstanceId, String activityId) {
        Long visited = activityMapper.selectCount(new LambdaQueryWrapper<BizActivity>()
                .eq(BizActivity::getFlowProcInstId, processInstanceId)
                .eq(BizActivity::getActivityId, activityId));
        return visited == null ? 1 : visited.intValue() + 1;
    }

    /**
     * 同一节点当前还在跑的实例数 —— 并行会签的序号
     */
    private int runningCount(String processInstanceId, String activityId) {
        Long running = activityMapper.selectCount(new LambdaQueryWrapper<BizActivity>()
                .eq(BizActivity::getFlowProcInstId, processInstanceId)
                .eq(BizActivity::getActivityId, activityId)
                .eq(BizActivity::getStatus, BizActivity.STATUS_RUNNING));
        return running == null ? 0 : running.intValue();
    }

    /**
     * procDefId → 业务 flowKey。先查缓存，再走版本表反查。
     */
    private String resolveFlowKey(String processDefinitionId) {
        if (processDefinitionId == null) {
            return null;
        }
        String cached = flowKeyCache.get(processDefinitionId);
        if (cached != null) {
            return cached;
        }
        FlowVersion version = versionMapper.selectOne(new LambdaQueryWrapper<FlowVersion>()
                .eq(FlowVersion::getFlowableProcessDefId, processDefinitionId)
                .last("LIMIT 1"));
        if (version == null) {
            return null;
        }
        FlowDefinition def = definitionMapper.selectById(version.getDefinitionId());
        if (def == null || def.getFlowKey() == null) {
            return null;
        }
        if (flowKeyCache.size() > 1000) {
            flowKeyCache.clear();
        }
        flowKeyCache.put(processDefinitionId, def.getFlowKey());
        return def.getFlowKey();
    }

    /**
     * 读引擎里的实时变量
     *
     * <p>不能用 {@link #instanceVariables(String)}（业务镜像）—— 那份只在任务提交后刷新，
     * 服务任务执行前后不变，diff 永远是空。这里必须问引擎要当前 execution 上的变量。
     */
    private Map<String, Object> executionVariables(String executionId) {
        if (executionId == null || executionId.isBlank()) {
            return Map.of();
        }
        try {
            RuntimeService runtimeService = runtimeServiceProvider.getIfAvailable();
            Map<String, Object> variables = runtimeService == null ? null : runtimeService.getVariables(executionId);
            return variables != null ? variables : Map.of();
        } catch (Exception e) {
            // 走到最后一个节点时 execution 可能已经被清掉，拿不到就只留 input
            log.debug("读取节点执行变量失败: execution={}", executionId, e);
            return Map.of();
        }
    }

    /**
     * 敏感键掩码 + 值转成可落库的形态（复杂对象序列化、超长截断）
     */
    private Map<String, Object> sanitize(Map<String, Object> variables) {
        if (variables == null || variables.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        variables.forEach((key, value) -> {
            if (key == null || key.isBlank()) {
                return;
            }
            result.put(key, isSensitive(key) ? MASK : plainValue(value));
        });
        return result;
    }

    private boolean isSensitive(String key) {
        String lower = key.toLowerCase();
        for (String part : SENSITIVE_KEY_PARTS) {
            if (lower.contains(part)) {
                return true;
            }
        }
        return false;
    }

    /** 复杂对象（Map / List）序列化成字符串，标量原样；值统一截断 */
    private Object plainValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String text) {
            return shorten(text, MAX_VALUE_LENGTH);
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value;
        }
        if (value instanceof Date date) {
            return date.toInstant().toString();
        }
        try {
            return shorten(objectMapper.writeValueAsString(value), MAX_VALUE_LENGTH);
        } catch (Exception e) {
            return shorten(String.valueOf(value), MAX_VALUE_LENGTH);
        }
    }

    private String shorten(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max) + "…";
    }

    private Object shorten(Object value, int max) {
        return value instanceof String text ? shorten(text, max) : value;
    }

    /**
     * 组装 context JSON：{@code {"input": …, "output": …}}
     *
     * <p>整份超过 {@link #MAX_CONTEXT_LENGTH} 时丢掉 output、把 input 的值再压一档 ——
     * 不能直接截断字符串，那样 JSON 就坏了。
     */
    private String buildContextJson(Map<String, Object> input, Map<String, Object> output) {
        Map<String, Object> context = new LinkedHashMap<>();
        context.put("input", input);
        if (output != null && !output.isEmpty()) {
            context.put("output", output);
        }
        String json = toJson(context);
        if (json == null || json.length() <= MAX_CONTEXT_LENGTH) {
            return json;
        }
        Map<String, Object> compact = new LinkedHashMap<>();
        input.forEach((key, value) -> compact.put(key, shorten(value, COMPACT_VALUE_LENGTH)));
        Map<String, Object> trimmed = new LinkedHashMap<>();
        trimmed.put("input", compact);
        trimmed.put("truncated", true);
        return toJson(trimmed);
    }

    /**
     * 执行完成：和进入时的快照比，变化的键就是这次执行产生的 output
     */
    private String withOutput(String contextJson, String executionId) {
        Map<String, Object> after = sanitize(executionVariables(executionId));
        Map<String, Object> input = readInput(contextJson);
        Map<String, Object> output = new LinkedHashMap<>();
        after.forEach((key, value) -> {
            // input 是从 JSON 反序列化回来的，数字类型会变（Long → Integer），按字符串比
            if (!input.containsKey(key) || !Objects.equals(String.valueOf(input.get(key)), String.valueOf(value))) {
                output.put(key, value);
            }
        });
        if (input.isEmpty() && output.isEmpty()) {
            return contextJson;
        }
        return buildContextJson(input, output);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readInput(String contextJson) {
        if (contextJson == null || contextJson.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> context = objectMapper.readValue(contextJson, Map.class);
            Object input = context.get("input");
            return input instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
        } catch (Exception e) {
            return Map.of();
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            log.debug("序列化执行上下文失败", e);
            return null;
        }
    }

    /**
     * 取流程实例上的变量 —— 业务单据 key / 业务类型从这儿来
     *
     * <p>读业务镜像表 {@code bpm_ru_flow_instance.variables}，不回查 Flowable 运行时变量。
     * 实例镜像是在流程启动之后才落库的，首个节点（开始事件 / 第一级审批）这时还取不到，
     * 由 {@code RuntimeServiceImpl#startProcess} 在镜像写好后补一次。
     */
    private Map<String, Object> instanceVariables(String processInstanceId) {
        if (processInstanceId == null) {
            return Map.of();
        }
        SysFlowInstance instance = instanceMapper.selectOne(new LambdaQueryWrapper<SysFlowInstance>()
                .eq(SysFlowInstance::getFlowableInstanceId, processInstanceId)
                .last("LIMIT 1"));
        if (instance == null || instance.getVariables() == null || instance.getVariables().isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed = objectMapper.readValue(instance.getVariables(), Map.class);
            return parsed != null ? parsed : Map.of();
        } catch (Exception e) {
            log.warn("解析实例变量快照失败: instance={}", processInstanceId, e);
            return Map.of();
        }
    }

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
}
