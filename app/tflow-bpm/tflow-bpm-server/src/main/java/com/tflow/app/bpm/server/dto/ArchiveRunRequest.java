package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;

/**
 * 触发一次归档的请求体 —— {@code POST /api/bpm-server/archive/run}。
 *
 * <p><b>一次调用做两件事（互相独立、各自一个时间窗）：</b>
 * <ol>
 *   <li><b>归档</b>：{@code windowStart <= bpm_ru_flow_instance.end_time < windowEnd} 的实例，
 *       连同任务 / 候选池 / 轨迹 / 日志整段<b>复制</b>进 {@code *_his}。这个阶段不删热表。</li>
 *   <li><b>清理</b>：把「{@code retentionDays} 天之前那个窗口」里已归档的数据从热表删掉。
 *       比如 {@code 2026-11-30 02:00} 跑，归档 {@code [11-29, 11-30)}，
 *       删的就是 {@code [11-22, 11-23)}。热表保留最近一周，查询、待办不受影响。</li>
 * </ol>
 *
 * <p>时间字段一律 {@link Date}（ISO-8601 或时间戳）。<b>两个窗口都可以不传，也可以只传一个</b>：
 * <ul>
 *   <li>不传归档窗口 → 接着上次的备份位点往后一天（首次运行回补「昨天一整天」）；</li>
 *   <li>不传清理窗口 → 归档窗口整体往前推 {@code retentionDays} 天。</li>
 * </ul>
 * 两者完全独立：只想补备份就把清理窗口留在空，只想清一批老数据就只给清理窗口。
 * 清理窗口是区间，{@code deleteStart} / {@code deleteEnd} 必须成对出现。
 */
@Data
public class ArchiveRunRequest {

    /**
     * 归档范围起（含）；不传按位点推算
     */
    private Date windowStart;

    /**
     * 归档范围止（不含）；不传则 {@code windowStart} + 1 天
     */
    private Date windowEnd;

    /**
     * 热表保留天数：删除窗口 = 归档窗口往前推这么多天，默认 7
     */
    private Integer retentionDays;

    /**
     * 清理范围起（含）—— 可选。
     *
     * <p>不传就由 {@code windowStart - retentionDays} 推出来（还会被清理位点和第一次备份的
     * 起点夹一下，保证删掉的一定有副本）。显式传了就<b>原样采用</b>，不再按保留天数重算、
     * 也不被位点改写：这既是「重跑某个历史任务」还原当时窗口的方式，
     * 也是「数据归档」页面里手工挑一段清理时间的方式。
     *
     * <p>传了它就要求 {@link #deleteEnd} 也一起传 —— 只给一头围不成区间。
     */
    private Date deleteStart;

    /**
     * 清理范围止（不含）
     */
    private Date deleteEnd;

    /**
     * 单批实例数，默认 500
     */
    private Integer batchSize;

    /**
     * 本次最多跑多少批，默认 20（约 1 万个实例）
     */
    private Integer maxBatches;
}
