--liquibase formatted sql

--changeset abel:202611251620-1 labels:biz-task-log context:biz-task-log
--comment: 新增任务流转日志表 —— 转办 / 代办 / 驳回 / 拒绝 / 撤销 的审计留痕

-- 只记不产生新任务、也不结束任务的流转操作（正常通过 / 跳过由 biz_task 行本身承载）。
-- 审批记录页「流转日志」读这张表，不参与任何流转判断。
CREATE TABLE biz_task_log
(
    id                BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
    tenant_id         BIGINT       NOT NULL COMMENT '租户id',
    flow_proc_inst_id VARCHAR(64)  NOT NULL COMMENT '流程实例id',
    flow_task_id      VARCHAR(64) NULL COMMENT 'Flowable taskId；流程级撤销为空',
    biz_task_id       BIGINT NULL COMMENT '关联biz_task主键；流程级撤销为空',
    task_def_key      VARCHAR(128) NULL COMMENT '节点定义key',
    task_name         VARCHAR(255) NULL COMMENT '节点名称',
    action            VARCHAR(32)  NOT NULL COMMENT 'transfer转办 delegate代办 delegate_finish代办完成 return驳回 reject拒绝 cancel撤销',
    from_user         VARCHAR(64) NULL COMMENT '发起人登录名',
    to_user           VARCHAR(64) NULL COMMENT '接收人登录名（转办/代办）',
    target_node_key   VARCHAR(128) NULL COMMENT '驳回目标节点key',
    target_node_name  VARCHAR(255) NULL COMMENT '驳回目标节点名称',
    comment           VARCHAR(500) NULL COMMENT '意见/说明',
    create_time       DATETIME     NOT NULL COMMENT '操作时间',
    INDEX             idx_task_log_instance (tenant_id, flow_proc_inst_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='任务流转日志表';

--rollback DROP TABLE biz_task_log;
