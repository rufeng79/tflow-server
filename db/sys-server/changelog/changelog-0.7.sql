--liquibase formatted sql

--changeset abel:202611241530-1 labels:position-dictionary context:position-dictionary
--comment: 职务变扁平字典 —— 去掉 position.parent_position_id（职务之间不再有汇报关系）

ALTER TABLE sys_server.position DROP FOREIGN KEY position_ibfk_2;

DROP INDEX parent_position_id ON sys_server.position;

ALTER TABLE sys_server.position DROP COLUMN `parent_position_id`;

--rollback ALTER TABLE sys_server.position ADD COLUMN `parent_position_id` BIGINT NULL COMMENT '上级业务职务';

--rollback CREATE INDEX parent_position_id ON sys_server.position (parent_position_id);

--rollback ALTER TABLE sys_server.position ADD CONSTRAINT position_ibfk_2 FOREIGN KEY (parent_position_id) REFERENCES sys_server.position (id);


--changeset abel:202611241530-2 labels:post-table context:post-table
--comment: 新增岗位表 —— 岗位 = 部门 + 职务，用户和岗位都只能挂在部门下面

CREATE TABLE sys_server.post
(
    id          BIGINT AUTO_INCREMENT
        PRIMARY KEY,
    tenant_id   BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    dept_id     BIGINT       NOT NULL COMMENT '所属部门',
    position_id BIGINT       NOT NULL COMMENT '关联职务（字典）',
    post_name   VARCHAR(100) NOT NULL COMMENT '岗位名称',
    post_code   VARCHAR(50)  NOT NULL COMMENT '岗位编码',
    sort        INT          NOT NULL DEFAULT 0 COMMENT '排序，越小越靠前',
    status      TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
    create_time DATETIME              DEFAULT CURRENT_TIMESTAMP NULL COMMENT '创建时间',
    CONSTRAINT uk_post_tenant_code UNIQUE (tenant_id, post_code),
    CONSTRAINT post_ibfk_1 FOREIGN KEY (dept_id) REFERENCES sys_server.dept (id),
    CONSTRAINT post_ibfk_2 FOREIGN KEY (position_id) REFERENCES sys_server.position (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='岗位：部门 + 职务';

CREATE INDEX idx_post_dept_id
    ON sys_server.post (dept_id);

CREATE INDEX idx_post_position_id
    ON sys_server.post (position_id);

--rollback DROP TABLE IF EXISTS sys_server.post;


--changeset abel:202611241530-3 labels:post-role context:post-role
--comment: 角色从职务挪到岗位 —— position_role 作废，换成 post_role

DROP TABLE IF EXISTS sys_server.position_role;

CREATE TABLE sys_server.post_role
(
    id        BIGINT AUTO_INCREMENT
        PRIMARY KEY,
    tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID',
    post_id   BIGINT NOT NULL,
    role_id   BIGINT NOT NULL,
    CONSTRAINT uk_post_role UNIQUE (post_id, role_id),
    CONSTRAINT post_role_ibfk_1 FOREIGN KEY (post_id) REFERENCES sys_server.post (id),
    CONSTRAINT post_role_ibfk_2 FOREIGN KEY (role_id) REFERENCES sys_server.role (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='岗位-角色绑定';

CREATE INDEX idx_post_role_role_id
    ON sys_server.post_role (role_id);

--rollback DROP TABLE IF EXISTS sys_server.post_role;


--changeset abel:202611241530-4 labels:user-post context:user-post
--comment: 用户-岗位任职记录 —— 替代 user_position（老的「用户-职务」按需求清空，上线后重新分配）

DROP TABLE IF EXISTS sys_server.user_position;

CREATE TABLE sys_server.user_post
(
    id        BIGINT AUTO_INCREMENT
        PRIMARY KEY,
    tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID',
    user_id   BIGINT NOT NULL,
    post_id   BIGINT NOT NULL,
    start_at  DATETIME   DEFAULT CURRENT_TIMESTAMP NULL COMMENT '任职开始时间',
    end_at    DATETIME   NULL COMMENT '离任时间，null 表示在职',
    status    TINYINT    DEFAULT 1 NULL COMMENT '1 在职 / 0 离任',
    CONSTRAINT uk_user_post UNIQUE (user_id, post_id),
    CONSTRAINT user_post_ibfk_1 FOREIGN KEY (user_id) REFERENCES sys_server.user (id),
    CONSTRAINT user_post_ibfk_2 FOREIGN KEY (post_id) REFERENCES sys_server.post (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户-岗位任职记录';

CREATE INDEX idx_user_post_post_id
    ON sys_server.user_post (post_id);

--rollback DROP TABLE IF EXISTS sys_server.user_post;


--changeset abel:202611241530-5 labels:user-post-ids context:user-post-ids
--comment: user 表冗余列 position_ids → post_ids（存的是在职岗位 id，存量清空）

ALTER TABLE sys_server.user
    CHANGE COLUMN `position_ids` `post_ids` JSON NULL COMMENT '冗余：在职岗位id列表（JSON 数组）';

UPDATE sys_server.user SET post_ids = NULL;

--rollback ALTER TABLE sys_server.user CHANGE COLUMN `post_ids` `position_ids` JSON NULL COMMENT '冗余：在职职务id列表（JSON 数组）';
