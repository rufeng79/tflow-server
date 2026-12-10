--liquibase formatted sql
-- 测试回滚表结构

--changeset abel:202610181058-1 labels:init context:init
--comment: init 



-- ================================================================
-- 11. 流程管理 - 表结构设计
-- 主从双表：sys_flow_definition（主记录）+ sys_flow_version（版本记录）
-- BPMN XML 部署/激活/挂起由 Flowable 引擎完成
-- ================================================================

-- ---------------------------------------------------------------
-- 1. 流程定义主表
-- ---------------------------------------------------------------
CREATE TABLE sys_flow_definition
(
    id               BIGINT AUTO_INCREMENT COMMENT '主记录主键',
    flow_key         VARCHAR(50)  NOT NULL COMMENT '流程编码（全局唯一，小写字母/数字/. _ -，1-50）',
    name             VARCHAR(100) NOT NULL COMMENT '流程名称',
    category         VARCHAR(50)  NOT NULL COMMENT '流程分类',
    description      VARCHAR(500)          DEFAULT NULL COMMENT '描述',
    latest_version   INT                   DEFAULT NULL COMMENT '最新版本号，刚创建未发布时为 NULL',
    last_deployed_at DATETIME              DEFAULT NULL COMMENT '最近一次部署时间，未部署时为 NULL',
    create_by        BIGINT COMMENT '创建人ID',
    create_time      DATETIME COMMENT '创建时间',
    update_by        BIGINT COMMENT '更新人ID',
    update_time      DATETIME COMMENT '更新时间',

    PRIMARY KEY (id),
    UNIQUE KEY uk_flow_key (flow_key),
    KEY idx_category (category),
    KEY idx_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='流程定义主表';

-- ---------------------------------------------------------------
-- 2. 流程版本表
-- ---------------------------------------------------------------
CREATE TABLE sys_flow_version
(
    id                     BIGINT AUTO_INCREMENT COMMENT '版本主键',
    definition_id          BIGINT       NOT NULL COMMENT '关联的主记录 id',
    version                INT          NOT NULL COMMENT '版本号（同一主记录内从 1 自增）',
    name                   VARCHAR(100)          DEFAULT NULL COMMENT '版本名称（默认取主记录 name）',
    status                 TINYINT      NOT NULL DEFAULT 0 COMMENT '状态：0 草稿 / 1 已部署 / 2 挂起',
    bpmn_xml               MEDIUMTEXT   NOT NULL COMMENT 'BPMN 2.0 XML 字符串',
    flowable_deployment_id VARCHAR(64)           DEFAULT NULL COMMENT 'Flowable ACT_RE_DEPLOYMENT.ID_（草稿时为 NULL）',
    flowable_process_def_id VARCHAR(64)         DEFAULT NULL COMMENT 'Flowable ACT_RE_PROCDEF.ID_（草稿时为 NULL）',
    deployed_at            DATETIME              DEFAULT NULL COMMENT '最近一次部署时间（草稿/挂起时为 NULL）',
    suspended_at           DATETIME              DEFAULT NULL COMMENT '最近一次挂起时间（未挂起时为 NULL）',
    create_by              BIGINT COMMENT '创建人ID',
    create_time            DATETIME COMMENT '创建时间',
    update_by              BIGINT COMMENT '更新人ID',
    update_time            DATETIME COMMENT '更新时间',

    PRIMARY KEY (id),
    UNIQUE KEY uk_def_version (definition_id, version),
    KEY idx_status (status),
    KEY idx_definition_id (definition_id),

    CONSTRAINT fk_flow_version_definition FOREIGN KEY (definition_id) REFERENCES sys_flow_definition (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='流程版本记录';

-- ================================================================
-- 12. 表单管理 - 表结构设计
-- 一个流程版本 (sys_flow_version) 下可挂多个表单；
-- form_key 在同一 version_id 内唯一，不同版本可重复
-- schema 用 MEDIUMTEXT 存整段 JSON，由前端表单设计器产出
-- ================================================================

CREATE TABLE sys_form
(
    id          BIGINT AUTO_INCREMENT COMMENT '表单主键',
    flow_id     BIGINT       NOT NULL COMMENT '所属 sys_flow_definition.id',
    version_id  BIGINT       NOT NULL COMMENT '所属 sys_flow_version.id',
    form_key    VARCHAR(50)  NOT NULL COMMENT '业务唯一编码（小写字母/数字/. _ -，1-50）',
    name        VARCHAR(100) NOT NULL COMMENT '表单名称',
    description VARCHAR(500)          DEFAULT NULL COMMENT '表单描述',
    form_schema MEDIUMTEXT            DEFAULT NULL COMMENT '表单设计器产出的 JSON 字符串',
    create_by   BIGINT COMMENT '创建人ID',
    create_time DATETIME COMMENT '创建时间',
    update_by   BIGINT COMMENT '更新人ID',
    update_time DATETIME COMMENT '更新时间',

    PRIMARY KEY (id),
    UNIQUE KEY uk_version_form_key (version_id, form_key),
    KEY idx_flow_id (flow_id),
    KEY idx_version_id (version_id),

    CONSTRAINT fk_form_flow        FOREIGN KEY (flow_id)    REFERENCES sys_flow_definition (id) ON DELETE RESTRICT,
    CONSTRAINT fk_form_flow_version FOREIGN KEY (version_id) REFERENCES sys_flow_version    (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='流程版本下的表单';


-- ================================================================
-- 13. 流程运行时镜像表：sys_flow_instance + sys_flow_task
-- 目的：listTasks / getTask / getCurrentTask 改为查 sys 表，
--       减少对 Flowable ACT_* 的直接依赖；写入由 Service 层 write-through。
-- ================================================================

-- ---------------------------------------------------------------
-- 1. 流程实例镜像表
-- ---------------------------------------------------------------
CREATE TABLE sys_flow_instance
(
    id                   BIGINT AUTO_INCREMENT COMMENT '主键',
    flowable_instance_id VARCHAR(64)  NOT NULL COMMENT 'Flowable ACT_HI_PROCINST / ACT_RU_EXECUTION 的 ID_（不带 PROC- 前缀）',
    flow_definition_id   BIGINT       NOT NULL COMMENT 'sys_flow_definition.id',
    flow_version_id      BIGINT       NOT NULL COMMENT 'sys_flow_version.id',
    start_by             BIGINT       NOT NULL COMMENT '发起人 sys_user.id',
    start_by_name        VARCHAR(64)  NOT NULL COMMENT '发起人用户名（快照）',
    start_time           DATETIME     NOT NULL COMMENT '发起时间',
    end_time             DATETIME         DEFAULT NULL COMMENT '结束时间（running 时为 NULL）',
    status               TINYINT      NOT NULL COMMENT '状态：1 running / 2 finished / 3 cancelled',
    current_task_key     VARCHAR(100)     DEFAULT NULL COMMENT '当前活动 userTask 的 taskDefinitionKey',
    current_task_name    VARCHAR(200)     DEFAULT NULL COMMENT '当前活动 userTask 的名称',

    create_by            BIGINT       DEFAULT NULL COMMENT '创建人ID',
    create_time          DATETIME     DEFAULT NULL COMMENT '创建时间',
    update_by            BIGINT       DEFAULT NULL COMMENT '更新人ID',
    update_time          DATETIME     DEFAULT NULL COMMENT '更新时间',

    PRIMARY KEY (id),
    UNIQUE KEY uk_flowable_instance_id (flowable_instance_id),
    KEY idx_start_by (start_by),
    KEY idx_status (status),
    KEY idx_flow_definition_id (flow_definition_id),
    KEY idx_flow_version_id (flow_version_id),

    CONSTRAINT fk_instance_flow_definition
        FOREIGN KEY (flow_definition_id) REFERENCES sys_flow_definition (id) ON DELETE RESTRICT,
    CONSTRAINT fk_instance_flow_version
        FOREIGN KEY (flow_version_id) REFERENCES sys_flow_version (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='流程运行时实例镜像表';

-- ---------------------------------------------------------------
-- 2. 任务镜像表（active + completed 共存）
-- ---------------------------------------------------------------
CREATE TABLE sys_flow_task
(
    id                  BIGINT AUTO_INCREMENT COMMENT '主键',
    flowable_task_id    VARCHAR(64)  NOT NULL COMMENT 'Flowable ACT_RU_TASK / ACT_HI_TASKINST 的 ID_（不带 TASK- 前缀）',
    flow_instance_id    BIGINT       NOT NULL COMMENT 'sys_flow_instance.id',
    task_key            VARCHAR(100) NOT NULL COMMENT 'taskDefinitionKey（BPMN userTask id）',
    task_name           VARCHAR(200)     DEFAULT NULL COMMENT 'userTask 显示名',
    assignee_username   VARCHAR(64)      DEFAULT NULL COMMENT 'Flowable assignee（约定为 sys_user.username）',
    assignee_user_id    BIGINT           DEFAULT NULL COMMENT 'sys_user.id 反查结果（denormalized）',
    assignee_name       VARCHAR(64)      DEFAULT NULL COMMENT 'assignee 用户名（快照）',
    create_time         DATETIME     NOT NULL COMMENT '任务创建时间',
    end_time            DATETIME         DEFAULT NULL COMMENT '任务结束时间（active 时为 NULL）',
    status              TINYINT      NOT NULL COMMENT '状态：1 active / 2 completed / 3 cancelled',

    create_by           BIGINT       DEFAULT NULL COMMENT '创建人ID',
    update_by           BIGINT       DEFAULT NULL COMMENT '更新人ID',
    update_time         DATETIME     DEFAULT NULL COMMENT '更新时间',

    PRIMARY KEY (id),
    UNIQUE KEY uk_flowable_task_id (flowable_task_id),
    KEY idx_flow_instance_id (flow_instance_id),
    KEY idx_assignee_username (assignee_username),
    KEY idx_status (status),

    CONSTRAINT fk_task_flow_instance
        FOREIGN KEY (flow_instance_id) REFERENCES sys_flow_instance (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='流程运行时任务镜像表';


-- ================================================================
-- sys_flow_instance 增加 result 字段
-- 流程结束时记录最终结果（pass / reject），running 时为 NULL
-- ================================================================
ALTER TABLE sys_flow_instance
    ADD COLUMN result VARCHAR(20) DEFAULT NULL COMMENT '流程最终结果（仅结束时写入）：pass / reject' AFTER status;


--rollback DROP TABLE IF EXISTS sys_flow_task;
--rollback DROP TABLE IF EXISTS sys_flow_instance;
--rollback DROP TABLE IF EXISTS sys_form;
--rollback DROP TABLE IF EXISTS sys_flow_version;
--rollback DROP TABLE IF EXISTS sys_flow_definition;