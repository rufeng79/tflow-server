--liquibase formatted sql

--changeset abel:202611230900-1 labels:flow-instance-attachment context:flow-instance-attachment
--comment: sys_flow_instance 增加 attachment_ids —— 发起流程时上传的附件（JSON 数组，元素是 sys_file.id）

-- 发起节点的附件只属于这个实例，不挂到某个 userTask 上，所以单独存一列。
-- 存的是 sys_file.id 数组（如 [101,102]），文件元数据仍以 sys_file 为准 ——
-- 这一列只表达「哪些附件属于这次发起」，不复制文件名 / 大小。
ALTER TABLE sys_flow_instance
    ADD COLUMN attachment_ids JSON NULL COMMENT '发起流程时的附件 id 数组（sys_file.id）' AFTER variables;

--rollback ALTER TABLE sys_flow_instance DROP COLUMN attachment_ids;

--changeset abel:202611230900-2 labels:biz-task-attachment context:biz-task-attachment
--comment: biz_task 增加 attachment_ids —— 该审批节点提交的附件（JSON 数组，元素是 sys_file.id）

-- 审批提交时和 variables / operations 一起落在任务行上，节点轨迹和实例附件聚合都读这一列，
-- 不再用 sys_file.biz_id 反查（sys_file 仍保留 biz_type/biz_id 作为反向索引）。
ALTER TABLE biz_task
    ADD COLUMN attachment_ids JSON NULL COMMENT '该审批节点提交的附件 id 数组（sys_file.id）' AFTER operations;

--rollback ALTER TABLE biz_task DROP COLUMN attachment_ids;
