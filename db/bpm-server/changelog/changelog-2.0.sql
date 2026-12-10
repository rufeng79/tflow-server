--liquibase formatted sql

--changeset abel:202611281130-1 labels:rename-tables context:rename-tables
--comment: 统一表名 —— bpm-server 的业务表统一 bpm_ 前缀（Flowable 自带的 ACT_/FLW_ 表不动）

-- 编号取 0.99 是为了「一定排在最后」：includeAll 按文件名字典序执行，
-- 0.20 会插到 0.2 和 0.3 之间，后面的 0.3~0.9 还在用旧表名，会直接失败。
-- 之后再加重命名类的变更，请继续用 > 0.99 的编号（如 1.0）。
-- 历史 changelog 里建的仍是旧名（sys_flow_* / biz_* / bpmn_*），这里一次性改名，
-- 保证新库（先按旧名建、再改）与存量库最终一致。
-- 外键约束会跟着被引用表一起被 InnoDB 自动重写，不需要单独处理；
-- 约束名（fk_flow_version_definition 等）只是标识，保留旧名。
RENAME TABLE
    `sys_flow_definition`   TO `bpm_flow_definition`,
    `sys_flow_version`      TO `bpm_flow_version`,
    `sys_flow_instance`     TO `bpm_flow_instance`,
    `sys_flow_auth`         TO `bpm_flow_auth`,
    `sys_form`              TO `bpm_form`,
    `sys_file`              TO `bpm_file`,
    `biz_activity`          TO `bpm_activity`,
    `biz_task`              TO `bpm_task`,
    `biz_task_candidate`    TO `bpm_task_candidate`,
    `biz_task_log`          TO `bpm_task_log`,
    `bpmn_process_def_node` TO `bpm_process_def_node`,
    `bpmn_node_candidate`   TO `bpm_node_candidate`;

--rollback RENAME TABLE
--rollback     `bpm_flow_definition`   TO `sys_flow_definition`,
--rollback     `bpm_flow_version`      TO `sys_flow_version`,
--rollback     `bpm_flow_instance`     TO `sys_flow_instance`,
--rollback     `bpm_flow_task`         TO `sys_flow_task`,
--rollback     `bpm_flow_auth`         TO `sys_flow_auth`,
--rollback     `bpm_form`              TO `sys_form`,
--rollback     `bpm_file`              TO `sys_file`,
--rollback     `bpm_activity`          TO `biz_activity`,
--rollback     `bpm_task`              TO `biz_task`,
--rollback     `bpm_task_candidate`    TO `biz_task_candidate`,
--rollback     `bpm_task_log`          TO `biz_task_log`,
--rollback     `bpm_process_def_node`  TO `bpmn_process_def_node`,
--rollback     `bpm_node_candidate`    TO `bpmn_node_candidate`;
