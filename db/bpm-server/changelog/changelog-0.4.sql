--liquibase formatted sql

--changeset abel:202611191030-1 labels:bpm-version-initial-form context:bpm-version-initial-form
--comment: sys_flow_version 加 initial_form_id —— 该版本的初始表单（发起流程时用的表单）

-- 不加外键：sys_form.version_id 已经指向 sys_flow_version，再加一条
-- sys_flow_version -> sys_form 的外键会成环；而且删版本时是「先删表单再删版本」，
-- 有外键的话版本引用了初始表单就会删不掉。
-- 初始表单被删掉时由应用层把引用置空（SysFormServiceImpl#deleteForm）。
ALTER TABLE sys_flow_version
    ADD COLUMN `initial_form_id` BIGINT DEFAULT NULL COMMENT '初始表单id（该版本下的 sys_form.id）' AFTER `description`;

--rollback ALTER TABLE sys_flow_version DROP COLUMN `initial_form_id`;
