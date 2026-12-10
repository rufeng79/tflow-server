package com.tflow.app.bpm.server.support;

import lombok.extern.slf4j.Slf4j;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEntityEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.engine.delegate.event.AbstractFlowableEngineEventListener;
import org.flowable.engine.delegate.event.FlowableEntityWithVariablesEvent;
import org.flowable.task.api.Task;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

/**
 * 监听 Flowable 的任务事件，把任务投影成业务任务（{@code bpm_ru_task}）。
 *
 * <p>注册方式见 {@link BizTaskEngineConfigurer} —— 引擎级监听器，
 * 对所有流程生效，不用往 BPMN 里塞 taskListener。
 *
 * <p>监听的事件：
 * <ul>
 *   <li>{@code TASK_CREATED} —— 任务生成 → 写 bpm_ru_task + 候选池 → 候选池落人 → 同人策略</li>
 *   <li>{@code TASK_ASSIGNED} —— 有人认领 → 补认领人、状态改处理中</li>
 *   <li>{@code TASK_COMPLETED} —— 审批完成 → 写状态、审批结果、备注</li>
 *   <li>{@code ENTITY_DELETED} —— 任务被删（流程终止）→ 还开着的标撤销</li>
 * </ul>
 *
 * <p>业务侧的「同一个人的节点怎么办」（自动通过 / 留痕 / 拦下）和「候选池能不能落到人」
 * 也在这里触发：任务投影落库之后先交给 {@link CandidateAssigneeResolver} 落处理人，
 * 再交给 {@link SameAssigneeHandler} 判同人 —— 发起、审批、退回进去的节点走的都是同一条路径。
 */
@Component
@Slf4j
public class BizTaskEventListener extends AbstractFlowableEngineEventListener {

    private final BizTaskWriter writer;

    /** 候选池 → 具体处理人（唯一候选人直接指派，一个都没有就跳过） */
    private final CandidateAssigneeResolver assigneeResolver;

    /** 申请人与处理人相同时的处理（策略见 {@code bpm.approval.same-assignee-policy}） */
    private final SameAssigneeHandler sameAssigneeHandler;

    public BizTaskEventListener(BizTaskWriter writer,
                                CandidateAssigneeResolver assigneeResolver,
                                SameAssigneeHandler sameAssigneeHandler) {
        super(Set.of(
                FlowableEngineEventType.TASK_CREATED,
                FlowableEngineEventType.TASK_ASSIGNED,
                FlowableEngineEventType.TASK_COMPLETED,
                FlowableEngineEventType.ENTITY_DELETED));
        this.writer = writer;
        this.assigneeResolver = assigneeResolver;
        this.sameAssigneeHandler = sameAssigneeHandler;
    }

    @Override
    protected void taskCreated(FlowableEngineEntityEvent event) {
        Task task = taskOf(event);
        if (task == null) {
            return;
        }
        handle(task, () -> {
            // 三步顺序不能换：
            // 1) 先投影业务任务（bpm_ru_task + 候选池）—— 后面两步都按 bpm_ru_task 上的行判断
            writer.onTaskCreated(task);

            // 2) 候选池落人：一个都匹配不上就跳过本节点，只有一个就直接指派。
            //    返回的就是解析出来的处理人（没解析出来时为 null）
            String assignee = assigneeResolver.resolve(task);

            // 3) 处理人 = 发起人时按策略处理。指派是第 2 步才发生的，
            //    所以要用解析结果而不是 task.getAssignee()（可能还是空）
            sameAssigneeHandler.onTaskCreated(task, assignee != null ? assignee : task.getAssignee());
        });
    }

    @Override
    protected void taskAssigned(FlowableEngineEntityEvent event) {
        Task task = taskOf(event);
        if (task == null) {
            return;
        }
        handle(task, () -> writer.onTaskAssigned(task));
    }

    @Override
    protected void taskCompleted(FlowableEngineEntityEvent event) {
        Task task = taskOf(event);
        if (task == null) {
            return;
        }
        // 完成事件带着 complete() 传进来的变量（审批动作 / 备注就在里面）
        Map<String, Object> variables = event instanceof FlowableEntityWithVariablesEvent varsEvent
                && varsEvent.getVariables() != null ? varsEvent.getVariables() : Map.of();
        handle(task, () -> writer.onTaskCompleted(task, variables));
    }

    @Override
    protected void entityDeleted(FlowableEngineEntityEvent event) {
        Task task = taskOf(event);
        if (task == null) {
            return;
        }
        handle(task, () -> writer.onTaskDeleted(task));
    }

    @Override
    public boolean isFailOnException() {
        // 业务投影写失败不该让流程挂掉
        return false;
    }

    /**
     * 执行写库逻辑，兜住异常
     */
    private void handle(Task task, Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            log.error("写业务任务失败: task={}", task.getId(), e);
        }
    }

    private Task taskOf(FlowableEngineEntityEvent event) {
        Object entity = event.getEntity();
        return entity instanceof Task task ? task : null;
    }
}
