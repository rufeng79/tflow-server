package com.tflow.app.bpm.server.support;

import com.tflow.app.bpm.server.service.BpmArchiveService;
import lombok.extern.slf4j.Slf4j;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEntityEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.engine.delegate.event.AbstractFlowableEngineEventListener;
import org.flowable.engine.delegate.event.FlowableCancelledEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Set;

/**
 * 监听「流程结束」事件，把该实例归档到 {@code bpm_*_his}。
 *
 * <p>注册方式和 {@link BizTaskEventListener} 一样：引擎级监听器（见
 * {@link BizTaskEngineConfigurer}），对所有流程生效，不用往 BPMN 里塞 listener。
 *
 * <p>监听的事件（都意味着这个流程实例不会再往下走了）：
 * <ul>
 *   <li>{@code PROCESS_COMPLETED} —— 正常走到结束事件</li>
 *   <li>{@code PROCESS_COMPLETED_WITH_TERMINATE_END_EVENT} —— 终止结束事件</li>
 *   <li>{@code PROCESS_COMPLETED_WITH_ERROR_END_EVENT} —— 错误结束事件</li>
 *   <li>{@code PROCESS_CANCELLED} —— 被删除（拒绝 / 撤销走的就是这条）</li>
 * </ul>
 *
 * <p><b>为什么在事务提交之后才复制：</b>事件是在 Flowable 的命令里同步派发的，那一刻
 * {@code bpm_ru_flow_instance} 的结束态（status / result / end_time）还没写进去 ——
 * 我们在 {@code approve} / {@code cancelInstance} 里是 {@code complete()} 返回之后才更新的。
 * 此刻复制会把「进行中」的版本固化进历史表（历史表靠 {@code INSERT IGNORE} 去重，
 * 之后真正的结束态再也盖不上）。所以这里只登记一个 afterCommit 回调，
 * 等事务提交、所有投影都落库之后再复制一次。
 *
 * <p>没有事务上下文时（理论上不会）直接同步执行，失败只记日志 ——
 * 日终的窗口归档任务会兜底把漏掉的实例补上。
 */
@Component
@Slf4j
public class FlowFinishArchiveListener extends AbstractFlowableEngineEventListener {

    private final BpmArchiveService archiveService;

    public FlowFinishArchiveListener(BpmArchiveService archiveService) {
        super(Set.of(
                FlowableEngineEventType.PROCESS_COMPLETED,
                FlowableEngineEventType.PROCESS_COMPLETED_WITH_TERMINATE_END_EVENT,
                FlowableEngineEventType.PROCESS_COMPLETED_WITH_ERROR_END_EVENT,
                FlowableEngineEventType.PROCESS_CANCELLED));
        this.archiveService = archiveService;
    }

    @Override
    protected void processCompleted(FlowableEngineEntityEvent event) {
        archiveAfterCommit(event.getProcessInstanceId());
    }

    @Override
    protected void processCompletedWithTerminateEnd(FlowableEngineEntityEvent event) {
        archiveAfterCommit(event.getProcessInstanceId());
    }

    @Override
    protected void processCompletedWithErrorEnd(FlowableEngineEntityEvent event) {
        archiveAfterCommit(event.getProcessInstanceId());
    }

    @Override
    protected void processCancelled(FlowableCancelledEvent event) {
        archiveAfterCommit(event.getProcessInstanceId());
    }

    @Override
    public boolean isFailOnException() {
        // 归档失败不该让流程挂掉：日终任务会补
        return false;
    }

    /**
     * 事务提交后归档；没有事务就当场归档
     */
    private void archiveAfterCommit(String processInstanceId) {
        if (processInstanceId == null || processInstanceId.isBlank()) {
            return;
        }
        Runnable archive = () -> {
            try {
                archiveService.archiveFinishedInstance(processInstanceId);
            } catch (Exception e) {
                // afterCommit 里抛异常会冒到调用方（审批接口），必须自己吞掉
                log.error("流程结束归档失败（交给日终任务补）：instance={}", processInstanceId, e);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    archive.run();
                }
            });
        } else {
            archive.run();
        }
    }
}
