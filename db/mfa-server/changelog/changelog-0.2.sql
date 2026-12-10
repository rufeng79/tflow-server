--liquibase formatted sql

--changeset abel:202611161500-1 labels:mfa-tenant context:mfa-tenant
--comment: sys_mfa_factor 加 tenant_id —— MFA 因子按租户隔离

-- 因子挂在用户身上，用户属于租户，所以因子也要带租户。
-- 租户拦截器按 tenant_id 过滤这张表：租户 A 查不到租户 B 的因子。
-- 存量数据都归平台（tenant_id = 1），跟 sys_server 各表一致。

ALTER TABLE sys_mfa_factor
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID，1=平台，>0 租户私有' AFTER id;

-- rollback ALTER TABLE sys_mfa_factor DROP COLUMN tenant_id;
