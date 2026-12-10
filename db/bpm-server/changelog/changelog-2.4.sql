--liquibase formatted sql

--changeset abel:202611301700-1 labels:bpm-shard context:bpm-shard
--comment: 分表 —— 运行时表改为 bpm_ru_*（按 tenant_id 取模三张）、历史表改为 bpm_his_*（按完成时间分季度）

-- 旧表（bpm_flow_instance / bpm_task / bpm_task_candidate / bpm_activity / bpm_task_log
-- 以及它们对应的 *_his）保留不动，本次只建新表、不搬存量数据；代码已全部改读写新表。
--
-- 分片规则（见 ShardingDataSourceConfig）：
--   bpm_ru_xxx    → bpm_ru_xxx_0 / _1 / _2，分片键 tenant_id，取模 3
--   bpm_his_xxx_  → bpm_his_xxx_2026q3 这种「年 + 季度」，每三个月一张
--
-- HIS 主表用 end_time 当分片键（流程查询的结束时间区间就是打在它上面），
-- 四张子表用 instance_complete_time —— 子表自己没有「实例什么时候结束」这一列，
-- 归档时从实例带一份过来，保证子表和主表落在同一个季度里。
--
-- 用 CREATE TABLE ... LIKE 建表：列 / 索引 / 唯一键一起复制，外键不会被复制
-- （分表之后本来也不能有跨分片的外键）。模板表先补上分片列，新表就自动带上。

-- ---------------------------------------------------------------
-- 1. 模板表补分片列
-- ---------------------------------------------------------------
-- 旧行填 1970 只是因为这一列 NOT NULL；旧表不再被读写，这个值不会出现在查询结果里。
ALTER TABLE bpm_flow_instance_his
    ADD COLUMN instance_complete_time DATETIME NOT NULL DEFAULT '1970-01-01 00:00:00'
        COMMENT '实例完成时间（= 实例 end_time，HIS 子表分片键）';
ALTER TABLE bpm_task_his
    ADD COLUMN instance_complete_time DATETIME NOT NULL DEFAULT '1970-01-01 00:00:00'
        COMMENT '实例完成时间（= 实例 end_time，HIS 子表分片键）';
ALTER TABLE bpm_task_candidate_his
    ADD COLUMN instance_complete_time DATETIME NOT NULL DEFAULT '1970-01-01 00:00:00'
        COMMENT '实例完成时间（= 实例 end_time，HIS 子表分片键）';
ALTER TABLE bpm_activity_his
    ADD COLUMN instance_complete_time DATETIME NOT NULL DEFAULT '1970-01-01 00:00:00'
        COMMENT '实例完成时间（= 实例 end_time，HIS 子表分片键）';
ALTER TABLE bpm_task_log_his
    ADD COLUMN instance_complete_time DATETIME NOT NULL DEFAULT '1970-01-01 00:00:00'
        COMMENT '实例完成时间（= 实例 end_time，HIS 子表分片键）';

-- ---------------------------------------------------------------
-- 2. RU：五张表 × 三张分表
-- ---------------------------------------------------------------
CREATE TABLE bpm_ru_flow_instance_0 LIKE bpm_flow_instance;
CREATE TABLE bpm_ru_flow_instance_1 LIKE bpm_flow_instance;
CREATE TABLE bpm_ru_flow_instance_2 LIKE bpm_flow_instance;

CREATE TABLE bpm_ru_task_0 LIKE bpm_task;
CREATE TABLE bpm_ru_task_1 LIKE bpm_task;
CREATE TABLE bpm_ru_task_2 LIKE bpm_task;

CREATE TABLE bpm_ru_task_candidate_0 LIKE bpm_task_candidate;
CREATE TABLE bpm_ru_task_candidate_1 LIKE bpm_task_candidate;
CREATE TABLE bpm_ru_task_candidate_2 LIKE bpm_task_candidate;

CREATE TABLE bpm_ru_activity_0 LIKE bpm_activity;
CREATE TABLE bpm_ru_activity_1 LIKE bpm_activity;
CREATE TABLE bpm_ru_activity_2 LIKE bpm_activity;

CREATE TABLE bpm_ru_task_log_0 LIKE bpm_task_log;
CREATE TABLE bpm_ru_task_log_1 LIKE bpm_task_log;
CREATE TABLE bpm_ru_task_log_2 LIKE bpm_task_log;

-- ---------------------------------------------------------------
-- 3. HIS：五张表 × 首期四个季度（2026q1 ~ 2027q4）
-- ---------------------------------------------------------------
-- 之后的季度用「数据归档 → 创建历史表」补建，别再手写到这里。
CREATE TABLE bpm_his_flow_instance_2026q1 LIKE bpm_flow_instance_his;
CREATE TABLE bpm_his_flow_instance_2026q2 LIKE bpm_flow_instance_his;
CREATE TABLE bpm_his_flow_instance_2026q3 LIKE bpm_flow_instance_his;
CREATE TABLE bpm_his_flow_instance_2026q4 LIKE bpm_flow_instance_his;

CREATE TABLE bpm_his_task_2026q1 LIKE bpm_task_his;
CREATE TABLE bpm_his_task_2026q2 LIKE bpm_task_his;
CREATE TABLE bpm_his_task_2026q3 LIKE bpm_task_his;
CREATE TABLE bpm_his_task_2026q4 LIKE bpm_task_his;

CREATE TABLE bpm_his_task_candidate_2026q1 LIKE bpm_task_candidate_his;
CREATE TABLE bpm_his_task_candidate_2026q2 LIKE bpm_task_candidate_his;
CREATE TABLE bpm_his_task_candidate_2026q3 LIKE bpm_task_candidate_his;
CREATE TABLE bpm_his_task_candidate_2026q4 LIKE bpm_task_candidate_his;

CREATE TABLE bpm_his_activity_2026q1 LIKE bpm_activity_his;
CREATE TABLE bpm_his_activity_2026q2 LIKE bpm_activity_his;
CREATE TABLE bpm_his_activity_2026q3 LIKE bpm_activity_his;
CREATE TABLE bpm_his_activity_2026q4 LIKE bpm_activity_his;

CREATE TABLE bpm_his_task_log_2026q1 LIKE bpm_task_log_his;
CREATE TABLE bpm_his_task_log_2026q2 LIKE bpm_task_log_his;
CREATE TABLE bpm_his_task_log_2026q3 LIKE bpm_task_log_his;
CREATE TABLE bpm_his_task_log_2026q4 LIKE bpm_task_log_his;

--rollback DROP TABLE IF EXISTS bpm_his_task_log_2027q2, bpm_his_task_log_2027q1, bpm_his_task_log_2026q4, bpm_his_task_log_2026q3;
--rollback DROP TABLE IF EXISTS bpm_his_activity_2027q2, bpm_his_activity_2027q1, bpm_his_activity_2026q4, bpm_his_activity_2026q3;
--rollback DROP TABLE IF EXISTS bpm_his_task_candidate_2027q2, bpm_his_task_candidate_2027q1, bpm_his_task_candidate_2026q4, bpm_his_task_candidate_2026q3;
--rollback DROP TABLE IF EXISTS bpm_his_task_2027q2, bpm_his_task_2027q1, bpm_his_task_2026q4, bpm_his_task_2026q3;
--rollback DROP TABLE IF EXISTS bpm_his_flow_instance_2027q2, bpm_his_flow_instance_2027q1, bpm_his_flow_instance_2026q4, bpm_his_flow_instance_2026q3;
--rollback DROP TABLE IF EXISTS bpm_ru_task_log_2, bpm_ru_task_log_1, bpm_ru_task_log_0;
--rollback DROP TABLE IF EXISTS bpm_ru_activity_2, bpm_ru_activity_1, bpm_ru_activity_0;
--rollback DROP TABLE IF EXISTS bpm_ru_task_candidate_2, bpm_ru_task_candidate_1, bpm_ru_task_candidate_0;
--rollback DROP TABLE IF EXISTS bpm_ru_task_2, bpm_ru_task_1, bpm_ru_task_0;
--rollback DROP TABLE IF EXISTS bpm_ru_flow_instance_2, bpm_ru_flow_instance_1, bpm_ru_flow_instance_0;
--rollback ALTER TABLE bpm_task_log_his DROP COLUMN instance_complete_time;
--rollback ALTER TABLE bpm_activity_his DROP COLUMN instance_complete_time;
--rollback ALTER TABLE bpm_task_candidate_his DROP COLUMN instance_complete_time;
--rollback ALTER TABLE bpm_task_his DROP COLUMN instance_complete_time;
--rollback ALTER TABLE bpm_flow_instance_his DROP COLUMN instance_complete_time;
