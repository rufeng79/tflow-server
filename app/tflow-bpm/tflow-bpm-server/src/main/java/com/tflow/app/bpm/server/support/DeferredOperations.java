package com.tflow.app.bpm.server.support;

import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.impl.util.CommandContextUtil;

/**
 * 把「完成任务」这类操作推迟到当前引擎命令的操作队列（agenda）里执行。
 *
 * <p>{@code TASK_CREATED} 是在 {@code TaskHelper.insertTask} 中途派发的 —— 任务实体刚进
 * 会话缓存，引擎自己的 {@code recordTaskCreated}（活动实例，画图 / 轨迹要用）还没跑。
 * 在这一刻直接 {@code complete} 会把任务连同它还没登记的活动实例一起删掉。
 * 投到 agenda 上，等当前 operation 结束、任务彻底就绪之后再执行，事务仍然是同一个。
 *
 * <p>拿不到命令上下文（不在引擎命令里调用，理论上不会发生）就直接同步执行。
 */
@Slf4j
public final class DeferredOperations {

    private DeferredOperations() {
    }

    /**
     * @param operation 要推迟执行的操作
     * @param taskId    仅用于日志
     */
    public static void runAfterCurrentOperation(Runnable operation, String taskId) {
        try {
            CommandContextUtil.getAgenda().planOperation(operation, null);
        } catch (Exception e) {
            log.debug("没有引擎命令上下文，改为同步执行: task={}", taskId, e);
            operation.run();
        }
    }
}
