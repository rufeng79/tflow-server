--liquibase formatted sql

--changeset abel:202611301100-1 labels:bpm-archive context:bpm-archive
--comment: 业务表归档 —— 按 end_time 把实例及其任务 / 轨迹 / 日志 / 候选池复制到 *_his，保留期之后再从热表清理

-- 归档判定只看 bpm_flow_instance.end_time 落在窗口内，目前只有
-- (tenant_id, status, start_time) 系索引，按 end_time 扫会退化成全表扫。
-- 清理阶段也按 end_time 取窗口，同一条索引两处都能用。
CREATE INDEX idx_status_end_time ON bpm_flow_instance (status, end_time);

-- ---------------------------------------------------------------
-- 冷表：结构与主表一致（LIKE 会连索引 / 唯一键一起复制，但不复制外键，
-- 这正是我们要的 —— 冷表不参与业务外键级联），末尾补一列归档时间。
-- 索引一起复制，所以按 start_time 查历史列表不需要另建索引。
-- ---------------------------------------------------------------
CREATE TABLE bpm_flow_instance_his LIKE bpm_flow_instance;
ALTER TABLE bpm_flow_instance_his
    ADD COLUMN archived_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '归档时间';

CREATE TABLE bpm_task_his LIKE bpm_task;
ALTER TABLE bpm_task_his
    ADD COLUMN archived_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '归档时间';

CREATE TABLE bpm_task_candidate_his LIKE bpm_task_candidate;
ALTER TABLE bpm_task_candidate_his
    ADD COLUMN archived_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '归档时间';

CREATE TABLE bpm_activity_his LIKE bpm_activity;
ALTER TABLE bpm_activity_his
    ADD COLUMN archived_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '归档时间';

CREATE TABLE bpm_task_log_his LIKE bpm_task_log;
ALTER TABLE bpm_task_log_his
    ADD COLUMN archived_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '归档时间';

-- ---------------------------------------------------------------
-- 归档流水：一次调用一行。两个时间窗各管一段：
--   window_start ~ window_end  归档（复制进 *_his，不删热表）
--   delete_start ~ delete_end  清理（把这段里已归档的数据从热表删掉，
--                              固定比归档窗口早「保留天数」，默认 7 天）
-- 位点只取「跑完整」的行（status = 1 且 has_more = 0）：
--   归档位点 = MAX(window_end)，下一次从这里往后接着搬；
--   查询切换位点 = MAX(delete_end)，查询早于它的走 *_his。
-- ---------------------------------------------------------------
CREATE TABLE bpm_archive_job
(
    id             BIGINT AUTO_INCREMENT
        PRIMARY KEY,
    window_start   DATETIME     NOT NULL COMMENT '归档窗口起（含），按 end_time 判定',
    window_end     DATETIME     NOT NULL COMMENT '归档窗口止（不含）',
    delete_start   DATETIME     NOT NULL COMMENT '删除窗口起（含），比归档窗口早保留天数',
    delete_end     DATETIME     NOT NULL COMMENT '删除窗口止（不含）',
    instance_count INT          NOT NULL DEFAULT 0 COMMENT '本次复制进历史表的实例数',
    deleted_count  INT          NOT NULL DEFAULT 0 COMMENT '本次从热表删掉的实例数',
    status         TINYINT      NOT NULL DEFAULT 0 COMMENT '0 进行中 / 1 成功 / 2 失败',
    has_more       TINYINT      NOT NULL DEFAULT 0 COMMENT '1 表示撞到批数上限，还有数据没处理完',
    error_msg      VARCHAR(1000) NULL COMMENT '失败原因 / 删除窗口两边对不上的差异',
    start_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '开始时间',
    finish_at      DATETIME     NULL COMMENT '结束时间',
    INDEX idx_job_window (window_end, status),
    INDEX idx_job_delete (delete_end, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='流程数据归档任务流水';

--rollback DROP TABLE IF EXISTS bpm_archive_job;
--rollback DROP TABLE IF EXISTS bpm_task_log_his;
--rollback DROP TABLE IF EXISTS bpm_activity_his;
--rollback DROP TABLE IF EXISTS bpm_task_candidate_his;
--rollback DROP TABLE IF EXISTS bpm_task_his;
--rollback DROP TABLE IF EXISTS bpm_flow_instance_his;
--rollback DROP INDEX idx_status_end_time ON bpm_flow_instance;
