--liquibase formatted sql

--changeset abel:202612071400-1 labels:mfa-tenant context:mfa-tenant
--comment: 补齐 MFA 表的 tenant_id —— 租户拦截器对所有表都会注入 tenant_id 列

-- mfa_factor 在 0.2 已加过 tenant_id；这里补另外两张表，否则 INSERT 会因为
-- "Unknown column 'tenant_id' in 'field list'" 失败（审计日志、因子模板都踩过）。
-- 存量数据统一归平台租户（1），与 sys_server 各表口径一致。

ALTER TABLE mfa_audit_log
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID，1=平台，>0 租户私有' AFTER id;

ALTER TABLE mfa_audit_log
    ADD KEY idx_tenant_id (tenant_id);

ALTER TABLE mfa_factor_template
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID，1=平台，>0 租户私有' AFTER id;

ALTER TABLE mfa_factor_template
    ADD KEY idx_tenant_id (tenant_id);

UPDATE sys_server.sys_oauth_client t SET t.is_platform_only = 0 WHERE t.id = 3;

--rollback ALTER TABLE mfa_factor_template DROP INDEX idx_tenant_id;
--rollback ALTER TABLE mfa_factor_template DROP COLUMN tenant_id;
--rollback ALTER TABLE mfa_audit_log DROP INDEX idx_tenant_id;
--rollback ALTER TABLE mfa_audit_log DROP COLUMN tenant_id;
