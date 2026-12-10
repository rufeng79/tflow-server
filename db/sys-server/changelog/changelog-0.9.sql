--liquibase formatted sql

--changeset abel:202611242145-1 labels:position-level-name context:position-level-name
--comment: 职务增加「职务等级名称」—— 同级的职务共用一个等级名（如 1 = 董事长级）

ALTER TABLE sys_server.position
    ADD COLUMN `pos_level_name` VARCHAR(50) NULL COMMENT '职务等级名称，同一等级取其中最大值展示';

--rollback ALTER TABLE sys_server.position DROP COLUMN `pos_level_name`;
