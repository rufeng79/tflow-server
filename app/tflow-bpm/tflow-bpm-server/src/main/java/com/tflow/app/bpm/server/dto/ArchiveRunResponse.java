package com.tflow.app.bpm.server.dto;

import com.tflow.app.bpm.server.entity.BpmArchiveJob;
import lombok.Data;

import java.util.Date;

/**
 * 一次归档的结果 —— 对应 {@code bpm_archive_job} 的一行。
 *
 * <p>{@link #windowStart} / {@link #windowEnd} 是<b>备份</b>窗口（复制到 {@code *_his} 的范围），
 * {@link #deleteStart} / {@link #deleteEnd} 是<b>清理</b>窗口（从热表清理的范围），
 * 后者固定比前者早 {@code retentionDays} 天。
 *
 * <p>进度分两段：备份 {@code archiveTotal → instanceCount}，清理 {@code purgeTotal → deletedCount}，
 * 各自的 {@code *Pending} 是「还没做到的数量」，正常跑完都是 0。
 */
@Data
public class ArchiveRunResponse {

    private Long jobId;

    /**
     * 备份窗口起（含），按 {@code end_time} 判定
     */
    private Date windowStart;

    /**
     * 备份窗口止（不含）
     */
    private Date windowEnd;

    /**
     * 清理窗口起（含），按 {@code end_time} 判定
     */
    private Date deleteStart;

    /**
     * 清理窗口止（不含）
     */
    private Date deleteEnd;

    /**
     * 需要备份的实例总数
     */
    private int archiveTotal;

    /**
     * 已复制进 {@code *_his} 的实例数
     */
    private int instanceCount;

    /**
     * 未备份的实例数
     */
    private int archivePending;

    /**
     * 需要删除的实例总数
     */
    private int purgeTotal;

    /**
     * 已从热表删掉的实例数
     */
    private int deletedCount;

    /**
     * 未删除的实例数
     */
    private int purgePending;

    /**
     * 0 进行中 / 1 备份成功 / 2 备份未完成 / 3 备份失败
     * / 4 清理成功 / 5 清理未完成 / 6 清理失败
     */
    private int status;

    /**
     * 状态文案，前端直接展示
     */
    private String statusText;

    /**
     * 失败原因；清理窗口两边对不上时，这里会写清 HIS / RU 的条数和差异 id
     */
    private String errorMsg;

    private Date startAt;

    private Date finishAt;

    /**
     * 可重跑：没跑完 / 失败了都允许（复制幂等、删除按历史表 id 也幂等），
     * 只有「清理成功」和「还在进行中」不给重跑
     */
    public boolean isRerunnable() {
        return status != BpmArchiveJob.STATUS_RUNNING && !BpmArchiveJob.finished(status);
    }
}
