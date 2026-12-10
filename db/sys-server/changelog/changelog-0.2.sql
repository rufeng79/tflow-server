--liquibase formatted sql

--changeset abel:202611131030-1 labels:user-redundant context:user-redundant
--comment: user 表冗余列 —— 职务 / 额外角色 id list（JSON 数组）、所属公司 / 子公司 id

ALTER TABLE sys_server.user
    ADD COLUMN `position_ids` JSON NULL COMMENT '冗余：在职职务id列表（JSON 数组）' AFTER `status`,
    ADD COLUMN `extra_role_ids` JSON NULL COMMENT '冗余：额外角色id列表（JSON 数组）' AFTER `position_ids`,
    ADD COLUMN `company_id` BIGINT DEFAULT NULL COMMENT '冗余：所属公司id（部门上溯最近的company）' AFTER `extra_role_ids`,
    ADD COLUMN `subsidiary_id` BIGINT DEFAULT NULL COMMENT '冗余：所属子公司id（部门上溯最近的subsidiary）' AFTER `company_id`;

CREATE INDEX company_id ON sys_server.user (company_id);

CREATE INDEX subsidiary_id ON sys_server.user (subsidiary_id);

--rollback ALTER TABLE sys_server.user DROP COLUMN `position_ids`, DROP COLUMN `extra_role_ids`, DROP COLUMN `company_id`, DROP COLUMN `subsidiary_id`;

--rollback DROP INDEX subsidiary_id ON sys_server.user;

--rollback DROP INDEX company_id ON sys_server.user;


--changeset abel:202611131030-2 labels:user-redundant context:user-redundant
--comment: 回填 user 表的冗余列（职务 / 额外角色 id list，JSON 数组）

UPDATE sys_server.user u
SET u.position_ids = COALESCE((SELECT CONCAT('[', GROUP_CONCAT(p.position_id ORDER BY p.position_id SEPARATOR ','), ']')
                               FROM sys_server.user_position p
                               WHERE p.user_id = u.id
                                 AND p.status = 1), '[]');

UPDATE sys_server.user u
SET u.extra_role_ids = COALESCE((SELECT CONCAT('[', GROUP_CONCAT(r.role_id ORDER BY r.role_id SEPARATOR ','), ']')
                                FROM sys_server.user_extra_role r
                                WHERE r.user_id = u.id), '[]');

--rollback UPDATE sys_server.user SET position_ids = NULL, extra_role_ids = NULL;


--changeset abel:202611131030-3 labels:user-redundant context:user-redundant
--comment: 回填 user 表的所属公司 / 子公司 id（部门树上溯，最多 4 层；更深的层级由应用侧刷新）

UPDATE sys_server.user u
    LEFT JOIN sys_server.dept d0 ON u.dept_id = d0.id
    LEFT JOIN sys_server.dept d1 ON d0.parent_id = d1.id
    LEFT JOIN sys_server.dept d2 ON d1.parent_id = d2.id
    LEFT JOIN sys_server.dept d3 ON d2.parent_id = d3.id
SET u.company_id = COALESCE(CASE WHEN d0.dept_type = 'company' THEN d0.id END,
                                CASE WHEN d1.dept_type = 'company' THEN d1.id END,
                                CASE WHEN d2.dept_type = 'company' THEN d2.id END,
                                CASE WHEN d3.dept_type = 'company' THEN d3.id END),
    u.subsidiary_id = COALESCE(CASE WHEN d0.dept_type = 'subsidiary' THEN d0.id END,
                                CASE WHEN d1.dept_type = 'subsidiary' THEN d1.id END,
                                CASE WHEN d2.dept_type = 'subsidiary' THEN d2.id END,
                                CASE WHEN d3.dept_type = 'subsidiary' THEN d3.id END);

--rollback UPDATE sys_server.user SET company_id = NULL, subsidiary_id = NULL;
