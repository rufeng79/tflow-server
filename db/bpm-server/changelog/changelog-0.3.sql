--liquibase formatted sql

--changeset abel:202611161700-1 labels:bpm-tenant context:bpm-tenant
--comment: bpm 业务表加 tenant_id —— 流程定义 / 版本 / 表单 / 实例 / 任务按租户隔离

-- 这五张表都是租户私有的：租户拦截器按 tenant_id 过滤，
-- 租户 A 看不到租户 B 的流程定义和运行中的实例。
-- 存量数据都归平台（tenant_id = 1），跟 sys_server / mfa_server 各表一致。

ALTER TABLE sys_flow_definition
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID，1=平台，>0 租户私有' AFTER id;

ALTER TABLE sys_flow_version
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID，1=平台，>0 租户私有' AFTER id;

ALTER TABLE sys_form
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID，1=平台，>0 租户私有' AFTER id;

ALTER TABLE sys_flow_instance
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID，1=平台，>0 租户私有' AFTER id;

ALTER TABLE sys_flow_task
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID，1=平台，>0 租户私有' AFTER id;

-- 流程编码改成「租户内唯一」—— 原来全局唯一，两个租户就没法用同一个 flow_key。
-- 应用层的查重（selectCount eq(flowKey)）本来就会被租户拦截器收窄到本租户，
-- 唯一键必须跟上，否则第二个租户建同名流程会直接撞 DB 约束报 500。
ALTER TABLE sys_flow_definition DROP INDEX uk_flow_key;

ALTER TABLE sys_flow_definition
    ADD CONSTRAINT uk_flow_tenant_key UNIQUE (tenant_id, flow_key);

--rollback ALTER TABLE sys_flow_definition DROP INDEX uk_flow_tenant_key;
--rollback ALTER TABLE sys_flow_definition ADD CONSTRAINT uk_flow_key UNIQUE (flow_key);
--rollback ALTER TABLE sys_flow_task DROP COLUMN tenant_id;
--rollback ALTER TABLE sys_flow_instance DROP COLUMN tenant_id;
--rollback ALTER TABLE sys_form DROP COLUMN tenant_id;
--rollback ALTER TABLE sys_flow_version DROP COLUMN tenant_id;
--rollback ALTER TABLE sys_flow_definition DROP COLUMN tenant_id;
