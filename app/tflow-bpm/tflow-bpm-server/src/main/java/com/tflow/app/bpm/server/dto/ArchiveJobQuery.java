package com.tflow.app.bpm.server.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.Date;

/**
 * 归档流水分页查询 —— {@code GET /api/bpm-server/archive/jobs}。
 *
 * <p>三个筛选条件都可省：状态精确匹配（前端「只看没成功的」用 2/3/5/6 分次筛，
 * 或者不筛自己看），窗口区间按 <b>备份窗口</b> 的起点 / 终点夹逼。
 *
 * <p>时间参数是 {@link Date}，按 ISO-8601 传（{@code 2026-11-22T00:00:00.000Z}），
 * 与 {@code RuntimeController} 的流程查询同口径。
 */
@Data
public class ArchiveJobQuery {

    private Integer page = 1;

    private Integer size = 10;

    /**
     * 状态精确匹配：0 进行中 / 1 备份成功 / 2 备份未完成 / 3 备份失败
     * / 4 清理成功 / 5 清理未完成 / 6 清理失败
     */
    private Integer status;

    /**
     * 备份窗口起点不早于该时间
     */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private Date windowStartFrom;

    /**
     * 备份窗口终点不晚于该时间
     */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private Date windowEndTo;
}
