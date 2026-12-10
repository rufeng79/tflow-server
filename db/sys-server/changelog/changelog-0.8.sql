--liquibase formatted sql

--changeset abel:202611241700-1 labels:position-level context:position-level
--comment: 职务增加「职务等级」—— 列表和下拉按等级升序展示（数字越小等级越高）

ALTER TABLE sys_server.position
    ADD COLUMN `pos_level` INT NOT NULL DEFAULT 100 COMMENT '职务等级，数字越小等级越高';

--rollback ALTER TABLE sys_server.position DROP COLUMN `pos_level`;
