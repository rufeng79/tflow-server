--liquibase formatted sql

--changeset abel:202611252100-1 labels:biz-task-proc-inst-index context:biz-task-proc-inst-index
--comment: biz_task 补「实例 + 状态」索引 —— 按流程实例取当前任务的所有查询共用

-- flow_proc_inst_id 一直没索引，但它是热路径：审批页 / 流程图 / 待办详情都按实例取任务，
-- 「我发起的」列表还用 exists 判断实例上还有没有开着的任务（每行一次）。
-- 表小的时候看不出来，任务量上去就是全表扫。
CREATE INDEX idx_tenant_proc_inst ON biz_task (tenant_id, flow_proc_inst_id, task_status);

--rollback DROP INDEX idx_tenant_proc_inst ON biz_task;
