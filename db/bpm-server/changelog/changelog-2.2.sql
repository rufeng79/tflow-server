--liquibase formatted sql

--changeset abel:202611281730-1 labels:bpm-candidate-task-index context:bpm-candidate-task-index
--comment: bpm_task_candidate 补 biz_task_id 索引 —— 认领校验与候选池回查都是按它取

-- 候选表是增长最快的一张：一个任务 × 每个候选主体一行（职务 / 职级按组织展开还会翻几倍）。
-- 之前只有 uk_task_candidate(flow_task_id, ...) 与 idx_tenant_candidate(type, code)，
-- 而代码里所有回查都是 WHERE biz_task_id = ?（认领前置校验、任务详情取候选池），
-- 没有索引就是每次都全表扫。表小的时候看不出来，候选上百万行后认领接口会直接卡住。
CREATE INDEX idx_tenant_biz_task ON bpm_task_candidate (tenant_id, biz_task_id);

--rollback DROP INDEX idx_tenant_biz_task ON bpm_task_candidate;


--changeset abel:202611281730-2 labels:bpm-instance-start-time-index context:bpm-instance-start-time-index
--comment: bpm_flow_instance 补「发起时间」索引 —— 流程查询列表默认按它倒序翻页

-- 列表 SQL 是 WHERE tenant_id = ? [AND status = ?] ORDER BY start_time DESC LIMIT ?。
-- 只有 start_by / status / flow_definition_id 这些单列索引，排序用不上索引，
-- 数据量上去就是「取出全部可见行 → filesort → 取 20 条」。
-- 一条给不带状态筛选的查询（走排序），一条给带状态筛选的（过滤 + 排序都用得上）。
CREATE INDEX idx_tenant_start_time ON bpm_flow_instance (tenant_id, start_time);
CREATE INDEX idx_tenant_status_start_time ON bpm_flow_instance (tenant_id, status, start_time);

--rollback DROP INDEX idx_tenant_start_time ON bpm_flow_instance;
--rollback DROP INDEX idx_tenant_status_start_time ON bpm_flow_instance;
