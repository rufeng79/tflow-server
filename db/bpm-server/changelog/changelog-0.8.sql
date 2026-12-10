--liquibase formatted sql

--changeset abel:202611221930-1 labels:flow-instance-variables context:flow-instance-variables
--comment: sys_flow_instance 补 variables —— 实例变量镜像，待办 / 流程详情直接读这一列，不回查 Flowable

-- 变量过去只有两个来源：Flowable 运行时的 ACT_RU_VARIABLE（实例跑着时能取）和
-- ACT_HI_VARINST（跑完只能取到最后值）。两处都是引擎表，历史等级一关就查不到，
-- 也跨不过「实例已结束」这道坎。
--
-- 改成 write-through：发起时整份写一次，之后每次任务提交把提交变量合并进来，
-- 业务表自己就是唯一来源。节点级的提交快照仍在 biz_task.variables 上。

ALTER TABLE sys_flow_instance
    ADD COLUMN `variables` JSON NULL COMMENT '流程变量快照（发起时写入，每次任务提交后增量合并）' AFTER `result`;

--rollback ALTER TABLE sys_flow_instance DROP COLUMN `variables`;
