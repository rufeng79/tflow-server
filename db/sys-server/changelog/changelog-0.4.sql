--liquibase formatted sql

--changeset abel:202611161600-1 labels:client-platform-only context:client-platform-only
--comment: sys_oauth_client 加 is_platform_only —— 标记哪些 client 只归平台用

-- 平台自己的几个内部 client（auth-server / sys-server / bpm-server / mfa-server）
-- 是平台专用的，租户不该拿来用；租户自建的 client 则是租户自己的。
-- 存量行都是 seed 出来的内部 client，所以默认值给 1。
-- 之后通过接口新建的 client 会显式写 0（租户自己的 client）。

ALTER TABLE sys_server.sys_oauth_client
    ADD COLUMN is_platform_only TINYINT NOT NULL DEFAULT 1 COMMENT '是否只能平台使用，1-是，0-否' AFTER tenant_id;

--rollback ALTER TABLE sys_server.sys_oauth_client DROP COLUMN is_platform_only;
