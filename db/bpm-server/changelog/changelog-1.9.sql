--liquibase formatted sql

--changeset abel:202611280900-1 labels:flow-auth context:flow-auth
--comment: 新增流程授权表 —— 流程定义可以按岗位 / 用户授权，只有被授权的岗位和用户才能发起

-- 一个流程定义可以同时授权给多个岗位和多个用户：
-- auth_type = 'post' 时用 post_id，auth_type = 'user' 时用 user_id。
-- 一条授权记录都没有的流程定义表示「不限制」，任何有发起权限的人都能发起（兼容存量数据）。
CREATE TABLE bpm_server.sys_flow_auth
(
    id                 BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
    tenant_id          BIGINT      NOT NULL COMMENT '租户id',
    flow_definition_id BIGINT      NOT NULL COMMENT 'sys_flow_definition.id',
    auth_type          VARCHAR(20) NOT NULL COMMENT '授权对象类型：post 岗位 / user 用户',
    post_id            BIGINT      NULL COMMENT '岗位 id（auth_type = post）',
    user_id            BIGINT      NULL COMMENT '用户 id（auth_type = user）',
    create_by          BIGINT      NULL COMMENT '创建人ID',
    create_time        DATETIME    NULL COMMENT '创建时间',
    update_by          BIGINT      NULL COMMENT '更新人ID',
    update_time        DATETIME    NULL COMMENT '更新时间',
    INDEX              idx_flow_auth_def (tenant_id, flow_definition_id),
    INDEX              idx_flow_auth_post (tenant_id, post_id),
    INDEX              idx_flow_auth_user (tenant_id, user_id),
    CONSTRAINT fk_flow_auth_definition
        FOREIGN KEY (flow_definition_id) REFERENCES sys_flow_definition (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='流程授权表';

--rollback DROP TABLE IF EXISTS sys_flow_auth;


--changeset abel:202611280900-2 labels:instance-dept-index context:instance-dept-index
--comment: sys_flow_instance 补「发起部门」索引 —— 流程查询按数据权限过滤部门时用

-- 数据权限把范围展开成部门 id 集合后，条件是 start_dept_id IN (...)。
-- 之前只有 start_by / status / flow_definition_id 单列索引，按部门过滤会走全表。
-- 不把 tenant_id 拼进来：它是 changelog-0.3 才加的列，而 0.3 的字典序排在 0.19 后面，
-- 新库按序执行时这一列还不存在。
CREATE INDEX idx_start_dept ON bpm_server.sys_flow_instance (start_dept_id);

--rollback DROP INDEX idx_start_dept ON sys_flow_instance;
