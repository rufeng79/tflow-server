--liquibase formatted sql

--changeset abel:202611111030-1 labels:user-profile context:user-profile
--comment: user-profile 新版系统管理 user 表补 phone 列（个人设置：手机号）

ALTER TABLE sys_server.user
    ADD COLUMN `phone` VARCHAR(20) DEFAULT NULL COMMENT '手机号' AFTER `email`;

--rollback ALTER TABLE sys_server.user DROP COLUMN `phone`;
