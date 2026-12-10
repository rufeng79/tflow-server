--liquibase formatted sql

--changeset abel:202611150834-1 labels:init-tenant context:init-tenant
--comment: init-tenant

--rollback: DROP TABLE IF EXISTS sys_server.tenant;
--rollback: ALTER TABLE sys_server.dept DROP COLUMN tenant_id;
--rollback: ALTER TABLE sys_server.dept DROP INDEX uk_dept_tenant_code;
--rollback: ALTER TABLE sys_server.dept ADD UNIQUE INDEX dept_code(dept_code);
--rollback: ALTER TABLE sys_server.position DROP COLUMN tenant_id;
--rollback: ALTER TABLE sys_server.position DROP INDEX uk_pos_tenant_code;
--rollback: ALTER TABLE sys_server.position ADD UNIQUE INDEX pos_code(pos_code);
--rollback: ALTER TABLE sys_server.role DROP COLUMN tenant_id;
--rollback: ALTER TABLE sys_server.role DROP INDEX uk_role_tenant_code;
--rollback: ALTER TABLE sys_server.role ADD UNIQUE INDEX role_code(role_code);
--rollback: ALTER TABLE sys_server.permission DROP COLUMN tenant_id;
--rollback: ALTER TABLE sys_server.permission DROP INDEX uk_perm_tenant_code;
--rollback: ALTER TABLE sys_server.permission ADD UNIQUE INDEX perm_code(perm_code);
--rollback: ALTER TABLE sys_server.sys_oauth_client DROP COLUMN tenant_id;
--rollback: DROP INDEX IF EXISTS idx_client_tenant_id ON sys_server.sys_oauth_client;
--rollback: ALTER TABLE sys_server.user DROP COLUMN tenant_id;
--rollback: ALTER TABLE sys_server.user DROP INDEX uk_user_tenant_username;
--rollback: ALTER TABLE sys_server.user ADD UNIQUE INDEX username(username);
--rollback: ALTER TABLE sys_server.position_role DROP COLUMN tenant_id;
--rollback: DROP INDEX IF EXISTS idx_pos_role_tenant_id ON sys_server.position_role;
--rollback: ALTER TABLE sys_server.role_perm DROP COLUMN tenant_id;
--rollback: DROP INDEX IF EXISTS idx_role_perm_tenant_id ON sys_server.role_perm;
--rollback: ALTER TABLE sys_server.user_extra_role DROP COLUMN tenant_id;
--rollback: DROP INDEX IF EXISTS idx_user_extra_role_tenant_id ON sys_server.user_extra_role;
--rollback: ALTER TABLE sys_server.user_position DROP COLUMN tenant_id;
--rollback: DROP INDEX IF EXISTS idx_user_pos_tenant_id ON sys_server.user_position;

CREATE TABLE sys_server.tenant
(
    id               BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '租户ID',
    tenant_name      VARCHAR(100) NOT NULL COMMENT '商户名称',
    tenant_code      VARCHAR(50)  NOT NULL COMMENT '商户编码（租户内唯一，业务标识）',
    contact_name     VARCHAR(50) NULL COMMENT '联系人',
    contact_phone    VARCHAR(50) NULL COMMENT '联系电话',
    email            VARCHAR(100) NULL COMMENT '商户邮箱',
    logo             VARCHAR(255) NULL COMMENT '商户logo地址',
    address          VARCHAR(255) NULL COMMENT '商户地址',
    business_license VARCHAR(255) NULL COMMENT '营业执照编号',
    status           TINYINT  DEFAULT 1 NULL COMMENT '状态：1正常 0禁用 -1注销',
    expire_time      DATETIME NULL COMMENT '租户/商户到期时间',
    remark           VARCHAR(500) NULL COMMENT '备注',
    create_time      DATETIME DEFAULT CURRENT_TIMESTAMP NULL,
    update_time      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP NULL,
    create_by        BIGINT NULL COMMENT '创建人user id（平台管理员）',
    update_by        BIGINT NULL COMMENT '修改人user id',
    CONSTRAINT uk_merchant_tenant_code UNIQUE (tenant_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='租户表';

-- 1. dept 部门表
ALTER TABLE sys_server.dept
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID，0=平台' AFTER id;
DROP INDEX dept_code on sys_server.dept;
ALTER TABLE sys_server.dept
    ADD CONSTRAINT uk_dept_tenant_code UNIQUE (tenant_id, dept_code);

-- 2. position 职务表
ALTER TABLE sys_server.position
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID，0=平台' AFTER id;
DROP INDEX pos_code on sys_server.position;
ALTER TABLE sys_server.position
    ADD CONSTRAINT uk_pos_tenant_code UNIQUE (tenant_id, pos_code);

-- 3. role 角色表
ALTER TABLE sys_server.role
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID，0=平台' AFTER id;
DROP INDEX role_code on sys_server.role;
ALTER TABLE sys_server.role
    ADD CONSTRAINT uk_role_tenant_code UNIQUE (tenant_id, role_code);

-- 4. permission 权限/菜单资源表
ALTER TABLE sys_server.permission
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID，0=平台公共资源（sys-server菜单），>0租户私有权限' AFTER id,
    ADD COLUMN is_platform_only INT NOT NULL DEFAULT 1 COMMENT '是否只能平台使用，1-是，0-否' AFTER tenant_id;
DROP INDEX perm_code on sys_server.permission;
ALTER TABLE sys_server.permission
    ADD CONSTRAINT uk_perm_tenant_code UNIQUE (tenant_id, perm_code);

-- 5. sys_oauth_client 客户端表（重点！对应之前client归属tenant_id）
ALTER TABLE sys_server.sys_oauth_client
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '客户端归属租户ID，0=平台自有客户端（sys-server）' AFTER id;
CREATE INDEX idx_client_tenant_id ON sys_server.sys_oauth_client (tenant_id);

-- 6. user 用户表
ALTER TABLE sys_server.user
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '用户所属租户ID，0=平台管理员' AFTER id;
DROP INDEX username on sys_server.user;
ALTER TABLE sys_server.user
    ADD CONSTRAINT uk_user_tenant_username UNIQUE (tenant_id, username);

-- 7. position_role 职务角色关联表
ALTER TABLE sys_server.position_role
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID' AFTER id;
-- 原有唯一约束 uk_pos_role (position_id,role_id) 已经是同租户内数据，业务层保证跨租户不会传错id
CREATE INDEX idx_pos_role_tenant_id ON sys_server.position_role (tenant_id);

-- 8. role_perm 角色权限关联表
ALTER TABLE sys_server.role_perm
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID' AFTER id;
ALTER TABLE sys_server.role_perm DROP FOREIGN KEY role_perm_ibfk_1;
ALTER TABLE sys_server.role_perm DROP FOREIGN KEY role_perm_ibfk_2;
DROP INDEX uk_role_perm on sys_server.role_perm;
ALTER TABLE sys_server.role_perm
    ADD CONSTRAINT uk_role_perm UNIQUE (tenant_id, role_id, perm_id);

-- 9. user_extra_role 用户额外角色关联表
ALTER TABLE sys_server.user_extra_role
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID' AFTER id;
CREATE INDEX idx_user_extra_role_tenant_id ON sys_server.user_extra_role (tenant_id);

-- 10. user_position 用户职务关联表
ALTER TABLE sys_server.user_position
    ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1 COMMENT '租户ID' AFTER id;
CREATE INDEX idx_user_pos_tenant_id ON sys_server.user_position (tenant_id);


INSERT INTO sys_server.tenant (id, tenant_name, tenant_code, contact_name, contact_phone, email, logo, address,
                               business_license, status, expire_time, remark, create_time, update_time, create_by,
                               update_by)
VALUES (1, '平台管理', 'admin', null, null, null, null, null, null, 1, null, '平台管理商户',
        NOW(), NOW(), 1, 1);
