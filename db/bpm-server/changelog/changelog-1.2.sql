--liquibase formatted sql

--changeset abel:202611241100-1 labels:flow-instance-start-attachment context:flow-instance-start-attachment
--comment: sys_flow_instance.attachment_ids 改名为 start_attachment_ids —— 列里只存发起节点的附件，改名避免和 biz_task 的同名列混淆

-- 同名两列（实例 / 任务）都是「附件 id 数组」，但语义不同：
-- 实例这列只装发起节点上传的，审批节点上传的落在 biz_task.attachment_ids。
ALTER TABLE sys_flow_instance
    CHANGE COLUMN `attachment_ids` `start_attachment_ids` JSON NULL COMMENT '发起流程时的附件 id 数组（sys_file.id）';

--rollback ALTER TABLE sys_flow_instance CHANGE COLUMN `start_attachment_ids` `attachment_ids` JSON NULL COMMENT '发起流程时的附件 id 数组（sys_file.id）';

--changeset abel:202611241100-2 labels:flow-instance-attachment-count context:flow-instance-attachment-count
--comment: sys_flow_instance 增加 attachment_count —— 发起 + 各审批节点上传的附件总数（不含表单字段里的附件）

-- 「附件」页签的数量要进详情页就能显示，不能等 attachments 接口；
-- 存成计数列后详情接口直接返回，不用为了一行数字把附件列表查一遍。
-- 只统计「添加附件」上传的（发起 attachmentIds / 审批 attachmentIds），
-- 表单 Upload 字段传的 extAttachmentIds 不算 —— 它们属于表单内容，不进附件页。
-- 默认 0 而不是 NULL：老数据 / 没附件时前端直接当数字用。
ALTER TABLE sys_flow_instance
    ADD COLUMN attachment_count INT NOT NULL DEFAULT 0 COMMENT '发起流程与审批节点上传的附件总数（不含表单字段里的附件）' AFTER start_attachment_ids;

-- 回填历史数据：发起节点 + 各审批节点的附件 id 数组长度之和
UPDATE sys_flow_instance i
SET i.attachment_count = COALESCE(JSON_LENGTH(i.start_attachment_ids), 0)
    + COALESCE((SELECT SUM(COALESCE(JSON_LENGTH(t.attachment_ids), 0))
                FROM biz_task t
                WHERE t.flow_proc_inst_id = i.flowable_instance_id), 0);

--rollback ALTER TABLE sys_flow_instance DROP COLUMN attachment_count;
