--liquibase formatted sql

--changeset abel:202611231500-1 labels:flow-instance-start-dept context:flow-instance-start-dept
--comment: sys_flow_instance 增加 start_dept_id —— 发起人所在部门快照，候选池 candidate_org_type=dept 时用

-- 候选组织范围新增「部门」这一档，和公司 / 子公司一样取「发起人所在」的组织，
-- 所以实例镜像上要快照发起人的 dept_id（来源 user.dept_id）。
ALTER TABLE sys_flow_instance
    ADD COLUMN start_dept_id BIGINT DEFAULT NULL COMMENT '发起人所在部门id（候选池 org_type=dept 时用）' AFTER start_subsidiary_id;

--rollback ALTER TABLE sys_flow_instance DROP COLUMN start_dept_id;

--changeset abel:202611231500-2 labels:candidate-org-type-comment context:candidate-org-type-comment
--comment: biz_task_candidate.candidate_org_type 注释补 dept 取值

-- 只改注释，不动数据：company 公司 / subsidiary 子公司 / dept 部门。
ALTER TABLE biz_task_candidate
    MODIFY COLUMN `candidate_org_type` VARCHAR(32) DEFAULT NULL COMMENT '候选来源组织类型：company 公司 / subsidiary 子公司 / dept 部门';

--rollback ALTER TABLE biz_task_candidate MODIFY COLUMN `candidate_org_type` VARCHAR(32) DEFAULT NULL COMMENT '候选来源组织类型：company 公司 / subsidiary 子公司';
