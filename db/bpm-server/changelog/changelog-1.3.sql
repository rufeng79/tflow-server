--liquibase formatted sql

--changeset abel:202611242200-1 labels:flow-instance-top-dept context:flow-instance-top-dept
--comment: sys_flow_instance 加发起人顶级部门快照 —— 候选池按「发起人所在 = 顶级部门」圈人时用

-- 顶级部门 = 发起人部门沿 parent 向上回溯到的最高一级「部门」类型的节点。
-- 发起时拍一份快照，后面的节点直接读它，不再回 sys 查部门树。
ALTER TABLE sys_flow_instance
    ADD COLUMN start_top_dept_id BIGINT DEFAULT NULL COMMENT '发起人所属顶级部门id（候选池 org_type=topDept 时用）' AFTER start_dept_id;

--rollback ALTER TABLE sys_flow_instance DROP COLUMN start_top_dept_id;

--changeset abel:202611242200-2 labels:candidate-type-comment context:candidate-type-comment
--comment: biz_task_candidate 的 candidate_type / candidate_org_type 注释补职级与顶级部门取值

-- 只改注释，不动数据：
-- candidate_type  1 用户 / 2 角色 / 3 职务 / 4 职级
-- candidate_org_type  company 公司 / subsidiary 子公司 / topDept 顶级部门 / dept 当前部门
ALTER TABLE biz_task_candidate
    MODIFY COLUMN `candidate_type` TINYINT NOT NULL COMMENT '候选类型：1 用户 / 2 角色 / 3 职务 / 4 职级';

ALTER TABLE biz_task_candidate
    MODIFY COLUMN `candidate_org_type` VARCHAR(32) DEFAULT NULL COMMENT '候选来源组织类型：company 公司 / subsidiary 子公司 / topDept 顶级部门 / dept 当前部门';

--rollback ALTER TABLE biz_task_candidate MODIFY COLUMN `candidate_org_type` VARCHAR(32) DEFAULT NULL COMMENT '候选来源组织类型：company 公司 / subsidiary 子公司 / dept 部门';
--rollback ALTER TABLE biz_task_candidate MODIFY COLUMN `candidate_type` TINYINT NOT NULL COMMENT '候选类型：1 用户 / 2 角色 / 3 职务';
