package com.tflow.app.bpm.server.entity;

import com.tflow.web.i18n.I18nUtils;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 归档任务流水 —— 对应表 {@code bpm_archive_job}，一次归档调用一行。
 *
 * <p><b>一次调用做两个时间窗：</b>
 * <ul>
 *   <li>{@link #windowStart} ~ {@link #windowEnd}：<b>备份</b>窗口，把这段
 *       {@code end_time} 的实例复制进 {@code *_his}；</li>
 *   <li>{@link #deleteStart} ~ {@link #deleteEnd}：<b>清理</b>窗口，把这段里
 *       已归档的数据从热表删掉，固定比备份窗口早 {@code retentionDays} 天。</li>
 * </ul>
 *
 * <p><b>状态只有一列，但带阶段信息</b>（见 {@link #status}）：它记的是「这次任务最后
 * 走到了哪一步」，所以既能表达备份的三态，也能表达清理的三态。
 *
 * <p><b>位点：</b>备份完成（{@code status in (1,4,5,6)}）的行才推进备份位点；
 * 清理完成（{@code status = 4}）的行才推进查询切换位点。失败 / 未完成的行不推进，
 * 下次重跑同一窗口（复制幂等、删除按历史表 id 也幂等）。
 *
 * <p>时间字段统一 {@link Date}，只有窗口计算在 service 里临时转 {@code LocalDateTime}。
 */
@Data
@TableName("bpm_archive_job")
public class BpmArchiveJob {

    /**
     * 进行中：刚插进来，备份还没收尾
     */
    public static final int STATUS_RUNNING = 0;

    /**
     * 备份成功：窗口内的实例已全部复制进 {@code *_his}，接下来（或已经）进清理阶段
     */
    public static final int STATUS_ARCHIVE_OK = 1;

    /**
     * 备份未完成：撞到本次批数上限，窗口内还有没搬完的
     */
    public static final int STATUS_ARCHIVE_INCOMPLETE = 2;

    /**
     * 备份失败：备份阶段抛异常，失败的那一批已回滚
     */
    public static final int STATUS_ARCHIVE_FAILED = 3;

    /**
     * 清理成功：备份完成，且清理窗口里该删的都删了
     */
    public static final int STATUS_PURGE_OK = 4;

    /**
     * 清理未完成：备份完成，但清理撞到批数上限，还有没删完的
     */
    public static final int STATUS_PURGE_INCOMPLETE = 5;

    /**
     * 清理失败：备份完成，但清理窗口两边对不上或抛异常，热表一条都没删
     */
    public static final int STATUS_PURGE_FAILED = 6;

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 备份窗口起（含），按 {@code end_time} 判定
     */
    private Date windowStart;

    /**
     * 备份窗口止（不含）
     */
    private Date windowEnd;

    /**
     * 清理窗口起（含）
     */
    private Date deleteStart;

    /**
     * 清理窗口止（不含）
     */
    private Date deleteEnd;

    /**
     * 已经复制进历史表的实例数
     */
    private Integer instanceCount;

    /**
     * 已经从热表删掉的实例数
     */
    private Integer deletedCount;

    /**
     * 需要备份的实例总数（本窗口内、跑之前还没进历史表的）
     */
    private Integer archiveTotal;

    /**
     * 未备份的实例数 —— 正常跑完是 0，未完成 / 失败时是这次没搬到的部分
     */
    private Integer archivePending;

    /**
     * 需要删除的实例总数（清理窗口内热表里的条数）
     */
    private Integer purgeTotal;

    /**
     * 未删除的实例数 —— 正常跑完是 0
     */
    private Integer purgePending;

    /**
     * 0 进行中 / 1 备份成功 / 2 备份未完成 / 3 备份失败 / 4 清理成功 / 5 清理未完成 / 6 清理失败
     */
    private Integer status;

    /**
     * 失败原因 / 清理窗口两边对不上的差异明细
     */
    private String errorMsg;

    private Date startAt;

    private Date finishAt;

    /**
     * 状态文案 —— 前端列表直接用，避免各页面各写一份映射
     */
    public static String statusText(Integer status) {
        if (status == null) {
            return I18nUtils.msg("bpm.archive.status.unknown");
        }
        return switch (status) {
            case STATUS_RUNNING -> I18nUtils.msg("bpm.archive.status.running");
            case STATUS_ARCHIVE_OK -> I18nUtils.msg("bpm.archive.status.archive_ok");
            case STATUS_ARCHIVE_INCOMPLETE -> I18nUtils.msg("bpm.archive.status.archive_incomplete");
            case STATUS_ARCHIVE_FAILED -> I18nUtils.msg("bpm.archive.status.archive_failed");
            case STATUS_PURGE_OK -> I18nUtils.msg("bpm.archive.status.purge_ok");
            case STATUS_PURGE_INCOMPLETE -> I18nUtils.msg("bpm.archive.status.purge_incomplete");
            case STATUS_PURGE_FAILED -> I18nUtils.msg("bpm.archive.status.purge_failed");
            default -> I18nUtils.msg("bpm.archive.status.unknown");
        };
    }

    /**
     * 备份是否已经完成（可能还没清理）
     */
    public static boolean backupFinished(Integer status) {
        return status != null && (status == STATUS_ARCHIVE_OK || status == STATUS_PURGE_OK
                || status == STATUS_PURGE_INCOMPLETE || status == STATUS_PURGE_FAILED);
    }

    /**
     * 是否全程成功 —— 只有清理成功才算这一次任务真的做完了
     */
    public static boolean finished(Integer status) {
        return status != null && status == STATUS_PURGE_OK;
    }
}
