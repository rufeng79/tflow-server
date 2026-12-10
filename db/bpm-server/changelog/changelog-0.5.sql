--liquibase formatted sql

--changeset abel:202611191030-1 labels:biz-task context:biz-task
--comment: biz-task

CREATE TABLE biz_task
(
    id                BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
    tenant_id         BIGINT       NOT NULL COMMENT '租户ID（你的多租户）',
    flow_task_id      VARCHAR(64)  NOT NULL COMMENT 'flowable原生taskId，唯一关联ID',
    flow_proc_inst_id VARCHAR(64)  NOT NULL COMMENT '流程实例ID',
    flow_def_id       VARCHAR(64)  NOT NULL COMMENT '流程定义ID',
    flow_def_key      VARCHAR(64)  NOT NULL COMMENT '流程定义key',
    task_def_key      VARCHAR(64)  NOT NULL COMMENT '节点定义key',
    task_name         VARCHAR(128) NOT NULL COMMENT '节点名称，如：二级审批',
    business_key      VARCHAR(128) NULL COMMENT '业务单据key，如请假单id',
    business_type     VARCHAR(64) NULL COMMENT '业务类型：leave、purchase',

    -- 执行人（认领人）
    assignee_id       BIGINT NULL COMMENT '认领人userId，为空=还未认领，候选池模式',

    -- 任务状态
    task_status       TINYINT      NOT NULL COMMENT '0待认领 1处理中 2已完成 3驳回 4撤销 5终止',
    due_time          DATETIME NULL COMMENT '到期时间',
    create_time       DATETIME     NOT NULL COMMENT '任务创建时间',
    claim_time        DATETIME NULL COMMENT '认领时间',
    complete_time     DATETIME NULL COMMENT '完成时间',

    -- 扩展：你自定义按钮审批结果、备注
    approve_result    VARCHAR(32) NULL COMMENT '审批结果：agree/reject',
    remark            VARCHAR(500) NULL COMMENT '审批备注',

    UNIQUE KEY uk_flow_task_id (flow_task_id),
    INDEX             idx_tenant_assignee (tenant_id, assignee_id),
    INDEX             idx_tenant_business_key (tenant_id, business_key),
    INDEX             idx_task_status (tenant_id, task_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='业务任务投影表';

-- 子表：候选主体表，一条候选一条记录，支持完美索引
CREATE TABLE biz_task_candidate
(
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id      BIGINT      NOT NULL,
    biz_task_id    BIGINT      NOT NULL COMMENT '关联biz_task主键',
    flow_task_id   VARCHAR(64) NOT NULL,
    candidate_type TINYINT     NOT NULL COMMENT '1 用户 2 角色 3 职务',
    candidate_code VARCHAR(64) NOT NULL COMMENT 'userId / roleCode / positionCode',
    UNIQUE KEY uk_task_candidate (flow_task_id, candidate_type, candidate_code),
    INDEX          idx_tenant_candidate (tenant_id, candidate_type, candidate_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='任务候选池子表';


CREATE TABLE bpmn_process_def_node
(
    id                         BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
    tenant_id                  BIGINT       NOT NULL COMMENT '租户id',
    proc_def_id                VARCHAR(128) NOT NULL COMMENT 'flowable流程定义id，procDefId（带版本）',
    proc_def_key               VARCHAR(128) NOT NULL COMMENT '流程定义key，如leave_apply',
    proc_def_version           INT          NOT NULL COMMENT '流程版本号',
    node_id                    VARCHAR(128) NOT NULL COMMENT 'bpmn内节点id：Task_1ah74bv',
    node_key                   VARCHAR(128) NOT NULL COMMENT '节点定义key，flowable原生key',
    node_name                  VARCHAR(255) NOT NULL COMMENT '节点名称：二级审批',
    node_type                  VARCHAR(32)  NOT NULL COMMENT '节点类型：userTask',

    -- 审批人核心配置（对应flowable:assignee / candidateUsers / candidateGroups）
    assignee_type              VARCHAR(32) NULL COMMENT '审批人类型：fixed固定用户 / expression表达式 / bean调用 / empty候选池',
    assignee_value             VARCHAR(512) NULL COMMENT 'assignee表达式或者固定值，例如 ${approver}',

    -- 多实例会签配置（你重点用到的并行会签）
    is_multi_instance          TINYINT  DEFAULT 0 COMMENT '是否多实例会签：0否 1是',
    multi_collection           VARCHAR(512) NULL COMMENT '多实例集合表达式 ${approverList}',
    multi_element_var          VARCHAR(128) NULL COMMENT '多实例循环变量名',
    multi_completion_condition VARCHAR(512) NULL COMMENT '会签完成条件 ${nrOfCompletedInstances >= nrOfInstances}',
    multi_instance_type        VARCHAR(32) NULL COMMENT 'parallel并行 / sequential串行',

    -- 表单相关
    form_key                   VARCHAR(255) NULL COMMENT '表单标识，前端用来加载表单schema',

    -- 自定义扩展属性（extensionElements，你之前xml上加的自定义属性）
    extension_json             JSON NULL COMMENT '节点上全部自定义扩展属性，{buttonList:[],remark:"xxx"}',

    -- 跳转、退回控制（前端自由退回、回显用）
    allow_reject               TINYINT  DEFAULT 1 COMMENT '是否允许驳回',
    allow_back                 TINYINT  DEFAULT 1 COMMENT '是否允许退回上一步',
    allow_rollback_to_any      TINYINT  DEFAULT 0 COMMENT '是否支持退回到任意节点',
    reject_target_node_key     VARCHAR(128) NULL COMMENT '固定驳回目标节点key',

    sort                       INT      DEFAULT 0 COMMENT '节点排序，用于流程进度横向展示',
    create_time                DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time                DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    UNIQUE KEY uk_tenant_proc_node (tenant_id, proc_def_id, node_id),
    INDEX                      idx_tenant_proc_key (tenant_id, proc_def_key, proc_def_version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='流程定义 - 用户任务节点主表';

CREATE TABLE bpmn_node_candidate
(
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    node_id         BIGINT       NOT NULL COMMENT '关联 bpmn_process_def_node 主键',
    proc_def_id     VARCHAR(128) NOT NULL COMMENT '冗余流程定义id，方便查询',
    candidate_type  TINYINT      NOT NULL COMMENT '1=用户 2=角色 3=职务',
    candidate_value VARCHAR(255) NOT NULL COMMENT '值：userId / roleCode / jobCode，支持UEL表达式',
    candidate_desc  VARCHAR(255) NULL COMMENT '描述，仅展示',
    create_time     DATETIME DEFAULT CURRENT_TIMESTAMP,

    UNIQUE KEY uk_node_candidate (node_id, candidate_type, candidate_value),
    INDEX           idx_tenant_candidate (tenant_id, candidate_type, candidate_value)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='节点候选审批人配置表';

--rollback DROP TABLE IF EXISTS biz_task;
--rollback DROP TABLE IF EXISTS biz_task_candidate;
--rollback DROP TABLE IF EXISTS bpmn_process_def_node;
--rollback DROP TABLE IF EXISTS bpmn_node_candidate;
