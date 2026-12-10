--liquibase formatted sql

--changeset abel:202611301400-1 labels:bpm-archive context:bpm-archive
--comment: 归档流水 —— 状态细分到「备份 / 清理」两个阶段，并补四个进度计数

-- 一次调用其实做了两件事（备份 + 清理），原来只有一个 status，
-- 表达不了「备份成功但清理失败」这种组合。现在状态值按「阶段 + 结果」编号：
--   0 进行中
--   1 备份成功      2 备份未完成    3 备份失败
--   4 清理成功      5 清理未完成    6 清理失败
-- 语义是「这次任务最后走到了哪一步」：备份没跑完（2）或跑挂（3）时不会进清理阶段，
-- 所以 1 只在中途出现（备份完成、清理还没收尾），重跑时按 1/2/3/5/6 都算「没成功」。
ALTER TABLE bpm_archive_job
    MODIFY COLUMN status TINYINT NOT NULL DEFAULT 0
        COMMENT '0 进行中 / 1 备份成功 / 2 备份未完成 / 3 备份失败 / 4 清理成功 / 5 清理未完成 / 6 清理失败',
    ADD COLUMN archive_total   INT NOT NULL DEFAULT 0 COMMENT '需要备份的实例总数' AFTER deleted_count,
    ADD COLUMN archive_pending INT NOT NULL DEFAULT 0 COMMENT '未备份的实例数' AFTER archive_total,
    ADD COLUMN purge_total     INT NOT NULL DEFAULT 0 COMMENT '需要删除的实例总数' AFTER archive_pending,
    ADD COLUMN purge_pending   INT NOT NULL DEFAULT 0 COMMENT '未删除的实例数' AFTER purge_total,
    DROP COLUMN has_more;

-- 列表默认按 id 倒序翻页，同时要能按状态筛「没成功的」
CREATE INDEX idx_job_status ON bpm_archive_job (status, id);

--rollback ALTER TABLE bpm_archive_job ADD COLUMN has_more TINYINT NOT NULL DEFAULT 0 COMMENT '1 表示撞到批数上限，还有数据没处理完';
--rollback ALTER TABLE bpm_archive_job DROP INDEX idx_job_status;
--rollback ALTER TABLE bpm_archive_job DROP COLUMN purge_pending, DROP COLUMN purge_total, DROP COLUMN archive_pending, DROP COLUMN archive_total;
--rollback ALTER TABLE bpm_archive_job MODIFY COLUMN status TINYINT NOT NULL DEFAULT 0 COMMENT '0 进行中 / 1 成功 / 2 失败';
