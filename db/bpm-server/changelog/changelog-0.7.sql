--liquibase formatted sql

--changeset abel:202611221630-1 labels:biz-task-extra context:biz-task-extra
--comment: biz_task 补 form_key / variables / operations —— 表单标识、处理时的变量快照、可执行按钮直接读列

-- 这几样原来都要回查 Flowable：formKey 找 BpmnModel、变量查 RuntimeService、
-- operations 解析 userTask 上的 flowable:operations 属性。任务处理时算一次存下来，之后直接读。

ALTER TABLE biz_task
    ADD COLUMN `form_key`   VARCHAR(255) DEFAULT NULL COMMENT '节点表单标识（BPMN userTask 的 flowable:formKey）' AFTER `task_name`,
    ADD COLUMN `variables`  JSON         NULL COMMENT '任务处理（审批提交）时写入的变量快照' AFTER `form_key`,
    ADD COLUMN `operations` JSON         NULL COMMENT '节点允许的操作，原始配置 JSON 数组：[{"code":"pass","name":"通过","buttonType":"primary","icon":"CheckCircleOutlined"}]' AFTER `variables`;

--rollback ALTER TABLE biz_task DROP COLUMN `operations`, DROP COLUMN `variables`, DROP COLUMN `form_key`;


--changeset abel:202611221630-2 labels:biz-activity context:biz-activity
--comment: biz_activity 流程 activity 轨迹表 —— 由 Flowable 引擎事件写入

-- 每个实例「每进入一次节点」一行：会签 5 个人 5 行（mi_index 区分），
-- 驳回 / 退回重走同一节点又是一行（visit_no 递增）。
-- 有了它，「流程走到哪、每个节点花了多久、谁经手」全部自己查，不再依赖 ACT_HI_ACTINST。

CREATE TABLE biz_activity
(
    id                BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键（自增顺序 = 进入顺序）',
    tenant_id         BIGINT       NOT NULL COMMENT '租户ID',
    flow_proc_inst_id VARCHAR(64)  NOT NULL COMMENT '流程实例id（Flowable，不带 PROC- 前缀）',
    flow_def_id       VARCHAR(128) NOT NULL COMMENT '流程定义id（Flowable procDefId，带版本）',
    flow_def_key      VARCHAR(64)  NULL COMMENT '流程定义key（业务 flowKey）',
    activity_id       VARCHAR(128) NOT NULL COMMENT 'BPMN 元素id（= Flowable activityId，= userTask 的 taskDefinitionKey）',
    activity_name     VARCHAR(255) NULL COMMENT '元素名称，XML 没写 name 时等于 activity_id',
    activity_type     VARCHAR(32)  NOT NULL COMMENT 'BPMN 类型：startEvent/userTask/serviceTask/exclusiveGateway/endEvent…',
    execution_id      VARCHAR(64)  NULL COMMENT 'Flowable executionId，并行分支追溯用',
    task_id           VARCHAR(64)  NULL COMMENT 'Flowable taskId（仅 userTask）',
    biz_task_id       BIGINT       NULL COMMENT 'biz_task.id（仅 userTask）',
    visit_no          INT          NOT NULL DEFAULT 1 COMMENT '同一 activity 第几次进入（驳回 / 退回重走时递增）',
    mi_index          INT          NOT NULL DEFAULT 0 COMMENT '并行会签里的第几个实例，0 起；非会签为 0',
    status            TINYINT      NOT NULL COMMENT '0 进行中 / 1 已完成 / 2 已取消（终止、撤回）',
    assignee          VARCHAR(64)  NULL COMMENT '处理人 username（仅 userTask）',
    action            VARCHAR(32)  NULL COMMENT '处理动作：pass / reject / return（仅 userTask）',
    start_time        DATETIME     NOT NULL COMMENT '进入节点时间',
    end_time          DATETIME     NULL COMMENT '离开节点时间（进行中为 NULL）',
    duration_ms       BIGINT       NULL COMMENT '耗时毫秒，节点瓶颈统计用',
    business_key      VARCHAR(128) NULL COMMENT '业务单据key（冗余，按单据串轨迹）',
    business_type     VARCHAR(64)  NULL COMMENT '业务类型（冗余）',

    UNIQUE KEY uk_activity_visit (tenant_id, flow_proc_inst_id, activity_id, visit_no),
    INDEX idx_activity_proc (tenant_id, flow_proc_inst_id, start_time, id),
    INDEX idx_activity_business (tenant_id, business_key),
    INDEX idx_activity_element (tenant_id, activity_id, status),
    INDEX idx_activity_biz_task (tenant_id, biz_task_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='流程运行 - activity 执行轨迹';

--rollback DROP TABLE IF EXISTS biz_activity;
