package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;

/**
 * 归档现状 —— {@code GET /api/bpm-server/archive/status}。
 *
 * <p>两个位点各管一件事：
 * <ul>
 *   <li>{@link #archiveWatermark}：已经<b>复制</b>到 {@code *_his} 到哪儿了。
 *       下一次不带参数调用会从这个时间点往后搬一天。</li>
 *   <li>{@link #queryBefore}：已经<b>从热表清理</b>到哪儿了（= 最近一次删除窗口的结束时间）。
 *       它只说明「热表最早还剩到哪儿」，流程查询不再按它选表 ——
 *       流程查询按状态选表（进行中查热表、已结束查历史表）。</li>
 * </ul>
 */
@Data
public class ArchiveStatusResponse {

    /**
     * 归档位点（已成功任务里最大的 {@code window_end}），从未归档过时为 {@code null}
     */
    private Date archiveWatermark;

    /**
     * 清理位点（已成功任务里最大的 {@code delete_end}）。
     * 早于它的数据热表里已经没有了，只剩 {@code bpm_his_flow_instance}
     */
    private Date queryBefore;

    /**
     * 下一次不带参数调用会归档的窗口
     */
    private Date nextWindowStart;

    private Date nextWindowEnd;

    /**
     * 下一次会从热表清理的窗口
     */
    private Date nextDeleteStart;

    private Date nextDeleteEnd;

    /**
     * 最近一次任务，没有跑过时为 {@code null}
     */
    private ArchiveRunResponse lastJob;
}
