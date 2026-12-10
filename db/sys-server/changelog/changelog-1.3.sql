--liquibase formatted sql

--changeset abel:202611271030-1 labels:post-role-data-scope context:post-role-data-scope
--comment: post_role 增加数据权限字段 —— 岗位-角色绑定同时决定「这个角色能看到多大范围的数据」

ALTER TABLE sys_server.post_role
    ADD COLUMN `data_scope` VARCHAR(20) NOT NULL DEFAULT 'SELF'
        COMMENT '数据权限范围：COMPANY/SUBSIDIARY/TOP_DEPT/DEPT/SELF' AFTER `role_id`,
    ADD COLUMN `data_scope_depts` VARCHAR(1000) NULL
        COMMENT '选填的部门 id，逗号分隔；填了就在 data_scope 基础上再限定到这些部门' AFTER `data_scope`;

-- 存量绑定按最保守的 SELF（仅本人）补值，需要放开的话在页面上改。
--rollback ALTER TABLE sys_server.post_role DROP COLUMN `data_scope_depts`;
--rollback ALTER TABLE sys_server.post_role DROP COLUMN `data_scope`;


--changeset abel:202611271030-2 labels:user-extra-role-post-scope context:user-extra-role-post-scope
--comment: user_extra_role 增加岗位与数据权限字段 —— 额外角色挂在具体岗位上，可覆盖同角色在 post_role 上的范围

ALTER TABLE sys_server.user_extra_role
    ADD COLUMN `post_id` BIGINT NOT NULL
    COMMENT '授权岗位' AFTER `role_id`,
    ADD COLUMN `data_scope` VARCHAR(20) NOT NULL
        COMMENT '覆盖同角色在 post_role 上的范围' AFTER `post_id`,
    ADD COLUMN `data_scope_depts` VARCHAR(1000) NULL
        COMMENT '选填的部门 id，逗号分隔' AFTER `data_scope`;

-- 先补 user_id 单列索引：旧唯一键 (user_id, role_id) 被 user_id 外键借用着，直接删会报
-- 「Cannot drop index needed in a foreign key constraint」。
CREATE INDEX idx_user_extra_role_user
    ON sys_server.user_extra_role (user_id);

CREATE INDEX idx_user_extra_role_post_id
    ON sys_server.user_extra_role (post_id);

ALTER TABLE sys_server.user_extra_role
    DROP INDEX uk_user_extra_role;

-- 同一用户在同一岗位上同一个角色只能有一条；
-- post_id 为 NULL 的历史数据不受约束（MySQL 唯一键不约束 NULL），由应用层按 user+role 判重。
ALTER TABLE sys_server.user_extra_role
    ADD CONSTRAINT uk_user_extra_role UNIQUE (user_id, post_id, role_id);

--rollback ALTER TABLE sys_server.user_extra_role DROP INDEX uk_user_extra_role;
-- 同一角色可能已经挂在多个岗位上，旧模型（user+role 唯一）表达不了，回滚时只保留 id 最小的一条
--rollback DELETE ur FROM sys_server.user_extra_role ur JOIN (SELECT user_id, role_id, MIN(id) AS keep_id FROM sys_server.user_extra_role GROUP BY user_id, role_id) t ON t.user_id = ur.user_id AND t.role_id = ur.role_id WHERE ur.id <> t.keep_id;
--rollback ALTER TABLE sys_server.user_extra_role ADD CONSTRAINT uk_user_extra_role UNIQUE (user_id, role_id);
--rollback DROP INDEX idx_user_extra_role_post_id ON sys_server.user_extra_role;
--rollback DROP INDEX idx_user_extra_role_user ON sys_server.user_extra_role;
--rollback ALTER TABLE sys_server.user_extra_role DROP COLUMN `data_scope_depts`;
--rollback ALTER TABLE sys_server.user_extra_role DROP COLUMN `data_scope`;
--rollback ALTER TABLE sys_server.user_extra_role DROP COLUMN `post_id`;
