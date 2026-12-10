package com.tflow.app.bpm.server.controller;

import com.tflow.app.bpm.server.dto.ArchiveJobQuery;
import com.tflow.app.bpm.server.dto.ArchiveRunRequest;
import com.tflow.app.bpm.server.dto.ArchiveRunResponse;
import com.tflow.app.bpm.server.dto.ArchiveStatusResponse;
import com.tflow.app.bpm.server.dto.HisTableCreateRequest;
import com.tflow.app.bpm.server.dto.HisTableCreateResponse;
import com.tflow.app.bpm.server.service.BpmArchiveService;
import com.tflow.app.bpm.server.service.impl.HisTableService;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.struct.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 数据归档端点 —— 流程业务表按 {@code end_time} 复制进 {@code *_his}，并清理保留期之前的热表数据。
 *
 * <p><b>一次调用两个时间窗：</b>{@code 2026-11-30 02:00} 跑，
 * 备份 {@code [11-29, 11-30)}、清理 {@code [11-22, 11-23)}（默认保留 7 天）。
 * 备份只复制不删，所以热表里始终留着最近一周，列表 / 待办 / 详情都还能查；
 * 清理时会先比对热表与历史表的 id，对不上就一条不删、把差异写进任务流水。
 *
 * <p><b>没有定时任务：</b>什么时候搬由调用方决定 —— 运维脚本 / 平台任务平台按天调一次
 * {@code POST /run}，或者「数据归档」页面上的「立即归档」。归档是重操作，放在进程里的 cron
 * 反而不好控制窗口和并发。
 *
 * <p><b>单次有限：</b>一次调用每个阶段最多跑 {@code maxBatches × batchSize} 个实例
 * （默认 20 × 500 = 1 万），状态会落成「备份未完成 / 清理未完成」，
 * 在流水列表里点「重跑」接着做即可 —— 这样单次 HTTP 不会跑成几十分钟、也不会卡住连接。
 *
 * <p><b>并发：</b>同一时间跑两个任务会互相抢同一批实例（后一个复制不到数据，不会出错），
 * 但为了不浪费，仍建议调用方串行。位点只取备份 / 清理已验证完整的那部分，并发不会让位点倒退。
 *
 * <p>鉴权：仅 {@code super_admin}（与 MFA 管理端点同口径）。归档是跨租户的平台操作，
 * 前端菜单也只在「当前操作商户 = 平台」时可见。
 */
@RestController
@RequestMapping("/api/bpm-server/archive")
@PreAuthorize("hasRole('super_admin')")
@RequiredArgsConstructor
public class ArchiveController {

    private final BpmArchiveService archiveService;

    private final HisTableService hisTableService;

    /**
     * 立即备份 + 清理一个时间窗口
     *
     * <p>请求体可省，<b>两个窗口也都可以省</b>：不传备份窗口就备份「上次位点往后一天」
     * （首次回补昨天一整天），不传清理窗口就由备份窗口往前推 {@code retentionDays}
     * （默认 7）天得到。只填一个窗口也合法 —— 只想补备份就只给备份窗口，
     * 只想清一批老数据就只给清理窗口。
     * 时间字段是 {@code java.util.Date}，JSON 里传 ISO-8601 或时间戳。
     */
    @PostMapping("/run")
    public Result<ArchiveRunResponse> run(@RequestBody(required = false) ArchiveRunRequest request) {
        return Result.ok(archiveService.archive(request));
    }

    /**
     * 重跑一个没成功的任务（备份未完成 / 备份失败 / 清理未完成 / 清理失败）
     *
     * <p>沿用它当时的两个窗口，不会因为隔了几天就跑到别的数据上；
     * 已清理成功的任务不允许重跑（会返回 400）。
     */
    @PostMapping("/jobs/{id}/rerun")
    public Result<ArchiveRunResponse> rerun(@PathVariable("id") Long id) {
        return Result.ok(archiveService.rerun(id));
    }

    /**
     * 两个位点（备份到哪儿 / 清理到哪儿）+ 下一次的两个窗口 + 最近一次任务
     */
    @GetMapping("/status")
    public Result<ArchiveStatusResponse> status() {
        return Result.ok(archiveService.status());
    }

    /**
     * 归档流水分页，最近的在前
     *
     * <p>可选筛选：{@code status} 精确匹配，{@code windowStartFrom} / {@code windowEndTo}
     * 夹逼备份窗口（ISO-8601）。
     */
    @GetMapping("/jobs")
    public Result<PageResponse<ArchiveRunResponse>> jobs(@ModelAttribute ArchiveJobQuery query) {
        return Result.ok(archiveService.pageJobs(query));
    }

    /**
     * 创建历史分表 —— HIS 表按完成时间每三个月一张，表不会自己长出来。
     *
     * <p>从<b>当前季度</b>开始往后建 {@code quarters} 个季度（含当前，默认 4 个 = 一年），
     * 每次建 5 张（实例 / 任务 / 候选池 / 轨迹 / 日志），已存在的直接跳过。
     * 归档本身在写之前也会自动补当前窗口的季度表，这里只是提前铺好，
     * 免得跨季度的第一天归档报「表不存在」。
     */
    @PostMapping("/his-tables")
    public Result<HisTableCreateResponse> createHisTables(
            @RequestBody(required = false) HisTableCreateRequest request) {
        return Result.ok(hisTableService.createNextQuarters(request == null ? null : request.getQuarters()));
    }
}
