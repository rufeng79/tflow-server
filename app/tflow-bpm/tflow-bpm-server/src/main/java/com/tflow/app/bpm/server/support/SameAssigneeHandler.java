package com.tflow.app.bpm.server.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.tflow.app.bpm.server.config.ApprovalProperties;
import com.tflow.app.bpm.server.config.SameAssigneePolicy;
import com.tflow.app.bpm.server.entity.BizTask;
import com.tflow.app.bpm.server.entity.SysFlowInstance;
import com.tflow.app.bpm.server.mapper.sharding.BizTaskMapper;
import com.tflow.app.bpm.server.mapper.sharding.SysFlowInstanceMapper;
import lombok.extern.slf4j.Slf4j;
import org.flowable.common.engine.impl.identity.Authentication;
import org.flowable.engine.TaskService;
import org.flowable.task.api.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * 「申请人与处理人是同一人」的统一处理。
 *
 * <p>策略由 {@code bpm.approval.same-assignee-policy} 决定（见 {@link SameAssigneePolicy}）：
 * <ul>
 *   <li>{@code auto_pass}（默认）—— 任务一生成就按通过处理，备注「发起人自审，自动通过」</li>
 *   <li>{@code mark} —— 照常由本人审批，只在 {@code bpm_ru_task.same_as_starter} 上留标记</li>
 *   <li>{@code forbid} —— 本人审批时拦掉（{@code TASK-403}）</li>
 *   <li>{@code ignore} —— 不做判断，只留标记</li>
 * </ul>
 *
 * <p><b>由 {@link BizTaskEventListener} 驱动</b>：任务创建事件（{@code TASK_CREATED}）落完
 * {@code bpm_ru_task}、候选池也落到人之后调 {@link #onTaskCreated(Task, String)}，
 * 业务层（{@code RuntimeServiceImpl}）不再主动调。
 * 这样「同一个人的节点」不管是从发起、审批还是退回进去的，处理方式都一致。
 *
 * <p><b>判定只读业务表</b>：发起人取 {@code bpm_ru_flow_instance.start_by_name}（发起时写好的快照），
 * 已自动通过的任务数取 {@code bpm_ru_task}，不回查 Flowable 的运行时 / 历史表。
 * 唯一的引擎侧依赖是 {@link Authentication} —— Flowable 的线程内认证用户，
 * 用来兜住「第一个任务创建时实例镜像还没落库」这个时序（那时当前用户就是发起人）。
 *
 * <p><b>只覆盖固定处理人</b>：任务的 {@code assignee} 有值才判定。候选池（候选职务 /
 * 候选职级 / 候选角色）在认领前没有 assignee，不在这套策略范围内。
 */
@Component
@Slf4j
public class SameAssigneeHandler {

    /** 自动通过时写进任务备注的文案（会落在 {@code bpm_ru_task.remark}） */
    public static final String AUTO_PASS_COMMENT = "发起人自审，自动通过";

    /**
     * 审批动作 / 备注的变量名 —— 与 {@code BizTaskWriter} 的读取约定一致；
     * 真正写进流程变量时要按 {@link VariablePrefixes#activityPrefix} 加节点前缀。
     */
    private static final String VAR_ACTION = "action";

    private static final String VAR_COMMENT = "comment";

    /** 自动通过动作记成 {@code pass}，与 {@code OperationEnum} 的通过码一致 */
    private static final String ACTION_PASS = "pass";

    private final ApprovalProperties properties;

    /**
     * Flowable 的 {@link TaskService} 用 {@link ObjectProvider} 懒取。
     *
     * <p>本类挂在引擎级事件监听器上 —— {@code BizTaskEngineConfigurer} 要等
     * {@code ProcessEngine} 建好才被调用。直接注入 {@code TaskService} 会形成
     * 「ProcessEngine → Configurer → 监听器 → 本类 → TaskService → ProcessEngine」的循环，
     * 容器启动直接失败。用 provider 到真正调用时才解析，环就断了。
     */
    private final ObjectProvider<TaskService> taskServiceProvider;

    private final BizTaskMapper bizTaskMapper;

    /** 实例镜像：发起人 / 是否结束都从这张业务表读 */
    private final SysFlowInstanceMapper instanceMapper;

    public SameAssigneeHandler(ApprovalProperties properties,
                               ObjectProvider<TaskService> taskServiceProvider,
                               BizTaskMapper bizTaskMapper,
                               SysFlowInstanceMapper instanceMapper) {
        this.properties = properties;
        this.taskServiceProvider = taskServiceProvider;
        this.bizTaskMapper = bizTaskMapper;
        this.instanceMapper = instanceMapper;
    }

    /**
     * 当前生效的策略
     */
    public SameAssigneePolicy policy() {
        return properties.resolvePolicy();
    }

    /**
     * 是否需要写「本人自审」标记（{@code bpm_ru_task.same_as_starter}）。
     *
     * <p>只有 {@link SameAssigneePolicy#IGNORE} 不写 —— 它表示完全维持旧行为，
     * 连标记都不落。其余策略都留痕，包括 {@code auto_pass}（自动通过也要能查到是自审）
     * 和 {@code forbid}（被拦下的尝试本身也说明配置有问题）。
     */
    public boolean shouldMark() {
        return policy() != SameAssigneePolicy.IGNORE;
    }

    /**
     * 任务的处理人是不是发起人
     */
    public boolean isStarter(Task task) {
        if (task == null) {
            return false;
        }
        return isStarter(task.getProcessInstanceId(), task.getAssignee());
    }

    /**
     * 指定实例上某个登录名是不是发起人（{@code bpm_ru_task} 上是登录名，不是用户 id）
     */
    public boolean isStarter(String flowableInstanceId, String username) {
        if (flowableInstanceId == null || username == null || username.isBlank()) {
            return false;
        }
        String starter = starterOf(flowableInstanceId);
        return starter != null && starter.equals(username);
    }

    /**
     * 流程实例的发起人登录名 —— 读 {@code bpm_ru_flow_instance.start_by_name}
     *
     * <p>镜像里没有（第一个任务创建时镜像还没插，见 {@code RuntimeServiceImpl#startProcess}
     * 的写入顺序）就退回 Flowable 的线程内认证用户：那个时刻正在发起流程的人就是发起人。
     * 两者都取不到才算判不出来。
     */
    public String starterOf(String flowableInstanceId) {
        if (flowableInstanceId == null) {
            return null;
        }
        SysFlowInstance instance = instanceMapper.selectOne(new LambdaQueryWrapper<SysFlowInstance>()
                .eq(SysFlowInstance::getFlowableInstanceId, flowableInstanceId)
                .last("LIMIT 1"));
        if (instance != null && instance.getStartByName() != null && !instance.getStartByName().isBlank()) {
            return instance.getStartByName();
        }
        String current = Authentication.getAuthenticatedUserId();
        return current == null || current.isBlank() ? null : current;
    }

    /**
     * 任务创建后调用（由 {@link BizTaskEventListener} 驱动）：处理人就是发起人时按策略处理。
     *
     * <p>只在 {@link SameAssigneePolicy#AUTO_PASS} 下动作，其余策略什么都不做
     * （{@code mark} / {@code ignore} 的标记在 {@code BizTaskWriter} 里已经写过，
     * {@code forbid} 在 {@code RuntimeServiceImpl#approve} 里拦）。
     *
     * <p>按任务粒度处理：会签节点里发起人是参与人之一时，只完成他自己那一票，
     * 其他人的任务照旧等人处理。下一节点如果还是发起人，引擎会再发一次任务创建事件，
     * 再走一遍这里 —— 不需要循环。
     *
     * @param assignee 最终处理人。任务对象上的 assignee 可能是刚由候选池解析出来的，
     *                 调用方拿到的是最新值，所以显式传进来，别依赖 {@code task.getAssignee()}
     */
    public void onTaskCreated(Task task, String assignee) {
        if (task == null || task.getId() == null || policy() != SameAssigneePolicy.AUTO_PASS) {
            return;
        }
        if (assignee == null || assignee.isBlank()) {
            // 候选池任务：认领前不知道是谁，不在这套策略范围内
            return;
        }
        String instanceId = task.getProcessInstanceId();
        if (instanceId == null) {
            return;
        }
        String starter = starterOf(instanceId);
        if (starter == null || !starter.equals(assignee)) {
            return;
        }

        // 连续跳过的上限：流程万一画成环、总是回到同一个人，不能无限循环。
        // 计数直接数 bpm_ru_task 上已自动通过的行 —— 同一实例跨请求、跨重启都算得准
        int maxSkip = Math.max(1, properties.getSameAssigneeMaxSkip());
        long autoPassed = countAutoPassed(instanceId);
        if (autoPassed >= maxSkip) {
            log.warn("申请人与处理人相同的节点超过 {} 个，停止自动通过: instance={} node={}",
                    maxSkip, instanceId, task.getTaskDefinitionKey());
            return;
        }

        log.info("申请人与处理人相同，自动通过: instance={} node={} task={}",
                instanceId, task.getTaskDefinitionKey(), task.getId());
        planComplete(task.getId(), task.getTaskDefinitionKey(), starter);
    }

    /**
     * 把「完成这个任务」推迟到当前引擎命令的操作队列里去执行 ——
     * 时序原因见 {@link DeferredOperations}。
     */
    private void planComplete(String flowTaskId, String taskDefKey, String starter) {
        DeferredOperations.runAfterCurrentOperation(
                () -> completeAsPass(flowTaskId, taskDefKey, starter), flowTaskId);
    }

    /**
     * 按「通过」完成一个任务，并把备注写成自动通过的原因。
     *
     * <p>变量名带节点前缀，这样 {@code BizTaskWriter#onTaskCompleted} 能按节点读回
     * {@code action} / {@code comment}，任务行上留下 {@code approveResult=pass}
     * 和备注「发起人自审，自动通过」。
     */
    private void completeAsPass(String flowTaskId, String taskDefKey, String starter) {
        String prefix = VariablePrefixes.activityPrefix(taskDefKey);
        Map<String, Object> variables = new HashMap<>(4);
        variables.put(prefix == null ? VAR_ACTION : prefix + VAR_ACTION, ACTION_PASS);
        variables.put(prefix == null ? VAR_COMMENT : prefix + VAR_COMMENT, AUTO_PASS_COMMENT);

        // 动作的执行人记成发起人自己 —— 轨迹上能看出是谁的名义过的。
        // 外层（发起 / 审批）也设过认证用户，结束后要还原，别把人弄丢了
        String previous = Authentication.getAuthenticatedUserId();
        Authentication.setAuthenticatedUserId(starter);
        try {
            taskServiceProvider.getObject().complete(flowTaskId, variables);
        } finally {
            Authentication.setAuthenticatedUserId(previous);
        }

        // 留痕兜底：TASK_COMPLETED 事件本来就会把 action / comment 写回 bpm_ru_task，
        // 万一事件变量没带过来（或监听器异常被吞），这里按结果再覆一次 ——
        // 「谁自审的」是审计依据，不能被事件链路的问题丢掉
        bizTaskMapper.update(null, new LambdaUpdateWrapper<BizTask>()
                .eq(BizTask::getFlowTaskId, flowTaskId)
                .set(BizTask::getTaskStatus, BizTask.STATUS_COMPLETED)
                .set(BizTask::getApproveResult, ACTION_PASS)
                .set(BizTask::getRemark, AUTO_PASS_COMMENT)
                .set(BizTask::getCompleteTime, new Date()));
    }

    /**
     * 这个实例上已经自动通过的任务数（{@code same_as_starter=1} 且备注是自动通过）
     */
    private long countAutoPassed(String flowableInstanceId) {
        Long count = bizTaskMapper.selectCount(new LambdaQueryWrapper<BizTask>()
                .eq(BizTask::getFlowProcInstId, flowableInstanceId)
                .eq(BizTask::getSameAsStarter, 1)
                .eq(BizTask::getRemark, AUTO_PASS_COMMENT));
        return count == null ? 0 : count;
    }
}
