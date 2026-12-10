--liquibase formatted sql

--changeset abel:202611121030-1 labels:bpm-flow-version context:bpm-flow-version
--comment: sys_flow_version 的 name（版本名称）改为 description（版本描述），版本不再有名称字段

ALTER TABLE sys_flow_version
    CHANGE COLUMN `name` `description` VARCHAR(500) DEFAULT NULL COMMENT '版本描述（默认取主记录 description）';

--rollback ALTER TABLE sys_flow_version CHANGE COLUMN `description` `name` VARCHAR(100) DEFAULT NULL COMMENT '版本名称（默认取主记录 name）';

--changeset abel:202611121030-2 labels:bpm-flow-version context:bpm-flow-version
--comment: latest_version 语义改为「当前生效（已部署）的最新版本号」，没有生效版本时为 NULL

ALTER TABLE sys_flow_definition
    MODIFY COLUMN `latest_version` INT DEFAULT NULL COMMENT '当前生效（已部署）的最新版本号，没有生效版本时为 NULL';

--rollback ALTER TABLE sys_flow_definition MODIFY COLUMN `latest_version` INT DEFAULT NULL COMMENT '最新版本号，刚创建未发布时为 NULL';
