--liquibase formatted sql

--changeset abel:202611252010-1 labels:biz-activity-context context:biz-activity-context
--comment: biz_activity 增加执行上下文列 —— 自动节点（serviceTask / scriptTask …）的输入 / 输出变量快照

-- 只记自动节点（没有 biz_task 的那些）：userTask 的上下文看 biz_task.variables 与 remark，不重复存。
-- 结构：{"input": {执行前可见的流程变量}, "output": {执行后新增 / 变化的变量}}
-- 写入方是 BizActivityWriter（引擎事件驱动），业务代码不用改；敏感键名脱敏、值截断后再落库。
ALTER TABLE biz_activity
    ADD COLUMN context_json MEDIUMTEXT NULL COMMENT '执行上下文 JSON：input 执行前变量快照 / output 执行后变化的变量（仅自动节点）';

--rollback ALTER TABLE biz_activity DROP COLUMN context_json;
