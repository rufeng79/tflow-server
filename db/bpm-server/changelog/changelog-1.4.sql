--liquibase formatted sql

--changeset abel:202611242355-1 labels:candidate-code-org-prefix context:candidate-code-org-prefix
--comment: biz_task_candidate.candidate_code 改存「组织id:编码」，并放宽长度（职务 / 角色编码本身最长 50）

-- 角色 / 职务 / 职级三类候选编码前面拼上组织 id（发起人所在的公司 / 子公司 / 顶级部门 / 当前部门）：
--   38:dev_supervisor  职务
--   38:3               职级
--   38:admin           角色
-- 候选用户仍是裸登录名。认领时按这些值直接 IN 匹配，组织范围不再单独比对。
ALTER TABLE biz_task_candidate
    MODIFY COLUMN `candidate_code` VARCHAR(128) NOT NULL COMMENT '候选值：1 用户=登录名；2 角色 / 3 职务 / 4 职级=组织id:编码';

--rollback ALTER TABLE biz_task_candidate MODIFY COLUMN `candidate_code` VARCHAR(64) NOT NULL COMMENT 'userId / roleCode / positionCode';
