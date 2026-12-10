--liquibase formatted sql

--changeset abel:202611201030-1 labels:bpm-instance-no-current-task context:bpm-instance-no-current-task
--comment: sys_flow_instance 去掉 current_task_key / current_task_name —— 当前任务由 biz_task 承载

-- 这两列只写不读（「我发起的」列表是从任务镜像聚合当前节点的），
-- 留着容易和 biz_task 的当前任务状态对不上，直接删掉。

ALTER TABLE sys_flow_instance
    DROP COLUMN `current_task_key`,
    DROP COLUMN `current_task_name`;

--rollback ALTER TABLE sys_flow_instance ADD COLUMN `current_task_key` VARCHAR(100) DEFAULT NULL COMMENT '当前活动 userTask 的 taskDefinitionKey', ADD COLUMN `current_task_name` VARCHAR(200) DEFAULT NULL COMMENT '当前活动 userTask 的名称';


--changeset abel:202611201100-1 labels:biz-task-candidate-org context:biz-task-candidate-org
--comment: biz_task_candidate 加候选的组织范围 —— candidate_org_type / candidate_org_id

-- 候选组（角色 / 职务）要按「发起人所在」的组织圈人：
-- candidate_org_type = 节点上的 candidateGroupOrgType（company 公司 / subsidiary 子公司），
-- candidate_org_id = 当前用户（发起人）所在的公司 / 子公司 id（登录时放在 JWT 里）。
ALTER TABLE biz_task_candidate
    ADD COLUMN `candidate_org_type` VARCHAR(32) DEFAULT NULL COMMENT '候选来源组织类型：company 公司 / subsidiary 子公司' AFTER `candidate_code`,
    ADD COLUMN `candidate_org_id` BIGINT DEFAULT NULL COMMENT '候选来源组织id（发起人所在的公司 / 子公司）' AFTER `candidate_org_type`;

CREATE INDEX idx_candidate_org ON biz_task_candidate (candidate_org_type, candidate_org_id);

--rollback DROP INDEX idx_candidate_org ON biz_task_candidate;

--rollback ALTER TABLE biz_task_candidate DROP COLUMN `candidate_org_type`, DROP COLUMN `candidate_org_id`;


--changeset abel:202611201130-1 labels:biz-task-candidate-org context:biz-task-candidate-org
--comment: sys_flow_instance 记下发起人所在的公司 / 子公司 —— 候选池按「发起人所在」圈人要用

-- 发起流程时从 token 里取发起人的公司 / 子公司 id 存一份快照，
-- 之后每个任务的候选池都按这份快照圈人（发起人中途调岗不影响已在跑的流程）。

ALTER TABLE sys_flow_instance
    ADD COLUMN `start_company_id` BIGINT DEFAULT NULL COMMENT '发起人所在公司id（发起时的快照）' AFTER `start_by_name`,
    ADD COLUMN `start_subsidiary_id` BIGINT DEFAULT NULL COMMENT '发起人所在子公司id（发起时的快照）' AFTER `start_company_id`;

--rollback ALTER TABLE sys_flow_instance DROP COLUMN `start_company_id`, DROP COLUMN `start_subsidiary_id`;


--changeset abel:202611201200-1 labels:biz-task-assignee context:biz-task-assignee
--comment: biz_task 的 assignee_id 改成 assignee —— 存用户的登录名

-- Flowable 的 assignee 本来就是登录名（sys_user.username），
-- 存 id 反而多一次用户服务查询，直接存登录名。

ALTER TABLE biz_task
    DROP INDEX idx_tenant_assignee,
    DROP COLUMN `assignee_id`,
    ADD COLUMN `assignee` VARCHAR(64) DEFAULT NULL COMMENT '认领人username（sys_user.username），为空=还未认领，候选池模式' AFTER `business_type`;

CREATE INDEX idx_tenant_assignee ON biz_task (tenant_id, assignee);

--rollback DROP INDEX idx_tenant_assignee ON biz_task;

--rollback ALTER TABLE biz_task DROP COLUMN `assignee`, ADD COLUMN `assignee_id` BIGINT NULL COMMENT '认领人userId，为空=还未认领，候选池模式';


--changeset abel:202611201300-1 labels:bpm-drop-task-mirror context:bpm-drop-task-mirror
--comment: 删掉 sys_flow_task 镜像表 —— 任务一律走 biz_task

-- sys_flow_task 只写不读了（待办 / 我发起的 / 当前任务 / 历史节点都改成查 biz_task），
-- 留着就是两份任务数据，容易和 biz_task 对不上。

DROP TABLE IF EXISTS sys_flow_task;

--rollback CREATE TABLE sys_flow_task
--rollback (
--rollback     id                  BIGINT AUTO_INCREMENT COMMENT '主键',
--rollback     tenant_id           BIGINT       NOT NULL COMMENT '租户ID',
--rollback     flowable_task_id    VARCHAR(64)  NOT NULL COMMENT 'Flowable ACT_RU_TASK / ACT_HI_TASKINST 的 ID_（不带 TASK- 前缀）',
--rollback     flow_instance_id    BIGINT       NOT NULL COMMENT 'sys_flow_instance.id',
--rollback     task_key            VARCHAR(100) NOT NULL COMMENT 'taskDefinitionKey（BPMN userTask id）',
--rollback     task_name           VARCHAR(200)     DEFAULT NULL COMMENT 'userTask 显示名',
--rollback     assignee_username   VARCHAR(64)      DEFAULT NULL COMMENT 'Flowable assignee（约定为 sys_user.username）',
--rollback     assignee_user_id    BIGINT           DEFAULT NULL COMMENT 'sys_user.id 反查结果（denormalized）',
--rollback     assignee_name       VARCHAR(64)      DEFAULT NULL COMMENT 'assignee 用户名（快照）',
--rollback     create_time         DATETIME     NOT NULL COMMENT '任务创建时间',
--rollback     end_time            DATETIME         DEFAULT NULL COMMENT '任务结束时间（active 时为 NULL）',
--rollback     status              TINYINT      NOT NULL COMMENT '状态：1 active / 2 completed / 3 cancelled',
--rollback     create_by           BIGINT       DEFAULT NULL COMMENT '创建人ID',
--rollback     update_by           BIGINT       DEFAULT NULL COMMENT '更新人ID',
--rollback     update_time         DATETIME     DEFAULT NULL COMMENT '更新时间',
--rollback     PRIMARY KEY (id),
--rollback     UNIQUE KEY uk_flowable_task_id (flowable_task_id),
--rollback     KEY idx_flow_instance_id (flow_instance_id),
--rollback     KEY idx_assignee_username (assignee_username),
--rollback     KEY idx_status (status),
--rollback     CONSTRAINT fk_task_flow_instance FOREIGN KEY (flow_instance_id) REFERENCES sys_flow_instance (id) ON DELETE CASCADE
--rollback ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='流程运行时任务镜像表';
