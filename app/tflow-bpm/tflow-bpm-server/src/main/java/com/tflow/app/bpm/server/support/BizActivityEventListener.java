package com.tflow.app.bpm.server.support;

import com.tflow.app.bpm.server.entity.BizActivity;
import lombok.extern.slf4j.Slf4j;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEntityEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.engine.delegate.event.AbstractFlowableEngineEventListener;
import org.flowable.engine.delegate.event.FlowableActivityCancelledEvent;
import org.flowable.engine.delegate.event.FlowableActivityEvent;
import org.flowable.engine.delegate.event.FlowableCancelledEvent;
import org.flowable.engine.delegate.event.FlowableSequenceFlowTakenEvent;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * 监听 Flowable 的 activity 事件，把流程轨迹写进 {@code bpm_ru_activity}。
 *
 * <p>注册方式和 {@link BizTaskEventListener} 一样：引擎级监听器（见
 * {@link BizTaskEngineConfigurer}），对所有流程生效，不用往 BPMN 里塞 listener。
 *
 * <p>监听的事件：
 * <ul>
 *   <li>{@code ACTIVITY_STARTED} —— 进入节点（事件 / 网关 / 服务任务 / 用户任务全覆盖）</li>
 *   <li>{@code ACTIVITY_COMPLETED} —— 离开节点，补耗时</li>
 *   <li>{@code ACTIVITY_CANCELLED} —— 节点被取消</li>
 *   <li>{@code SEQUENCEFLOW_TAKEN} —— 走了一条连线（连线不是 FlowNode，只发这个事件）</li>
 *   <li>{@code PROCESS_COMPLETED} / 终止 / {@code PROCESS_CANCELLED} —— 收尾还开着的节点</li>
 * </ul>
 */
@Component
@Slf4j
public class BizActivityEventListener extends AbstractFlowableEngineEventListener {

    private final BizActivityWriter writer;

    public BizActivityEventListener(BizActivityWriter writer) {
        super(Set.of(
                FlowableEngineEventType.ACTIVITY_STARTED,
                FlowableEngineEventType.ACTIVITY_COMPLETED,
                FlowableEngineEventType.ACTIVITY_CANCELLED,
                FlowableEngineEventType.SEQUENCEFLOW_TAKEN,
                FlowableEngineEventType.PROCESS_COMPLETED,
                FlowableEngineEventType.PROCESS_COMPLETED_WITH_TERMINATE_END_EVENT,
                FlowableEngineEventType.PROCESS_CANCELLED));
        this.writer = writer;
    }

    @Override
    protected void activityStarted(FlowableActivityEvent event) {
        handle(event, () -> writer.onActivityStarted(event));
    }

    @Override
    protected void activityCompleted(FlowableActivityEvent event) {
        handle(event, () -> writer.onActivityFinished(event, BizActivity.STATUS_COMPLETED));
    }

    @Override
    protected void activityCancelled(FlowableActivityCancelledEvent event) {
        handle(event, () -> writer.onActivityFinished(event, BizActivity.STATUS_CANCELLED));
    }

    @Override
    protected void sequenceFlowTaken(FlowableSequenceFlowTakenEvent event) {
        handle(event, () -> writer.onSequenceFlowTaken(event));
    }

    @Override
    protected void processCompleted(FlowableEngineEntityEvent event) {
        handle(event, () -> writer.closeRemaining(event.getProcessInstanceId(), BizActivity.STATUS_CANCELLED));
    }

    @Override
    protected void processCompletedWithTerminateEnd(FlowableEngineEntityEvent event) {
        handle(event, () -> writer.closeRemaining(event.getProcessInstanceId(), BizActivity.STATUS_CANCELLED));
    }

    @Override
    protected void processCancelled(FlowableCancelledEvent event) {
        handle(event, () -> writer.closeRemaining(event.getProcessInstanceId(), BizActivity.STATUS_CANCELLED));
    }

    @Override
    public boolean isFailOnException() {
        // 轨迹写失败不该让流程挂掉
        return false;
    }

    /**
     * 执行写库逻辑，兜住异常
     */
    private void handle(FlowableEngineEvent event, Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            log.error("写流程轨迹失败: instance={}, activity={}",
                    event.getProcessInstanceId(), event instanceof FlowableActivityEvent a ? a.getActivityId() : null, e);
        }
    }
}
