--liquibase formatted sql

--changeset abel:202611250940-1 labels:biz-task-same-as-starter context:biz-task-same-as-starter
--comment: biz_task 加「处理人是否与发起人相同」标记 —— 申请人与处理人是同一人时留痕

-- 建任务时按登录名比对写死（0 否 / 1 是），与策略无关：
--   auto_pass 这类任务会被立即自动通过（approveResult=pass + 备注「发起人自审，自动通过」）
--   mark / forbid / ignore 时这一列给前端显示「本人自审」，也给审计查「自己批自己」
ALTER TABLE biz_task
    ADD COLUMN `same_as_starter` TINYINT NOT NULL DEFAULT 0 COMMENT '处理人是否与发起人相同：0 否 / 1 是' AFTER `task_status`;

--rollback ALTER TABLE biz_task DROP COLUMN `same_as_starter`;
