package com.tflow.app.bpm.server.service;

import com.tflow.app.bpm.server.dto.ArchiveJobQuery;
import com.tflow.app.bpm.server.dto.ArchiveRunRequest;
import com.tflow.app.bpm.server.dto.ArchiveRunResponse;
import com.tflow.app.bpm.server.dto.ArchiveStatusResponse;
import com.tflow.function.common.struct.PageResponse;

import java.util.Date;

/**
 * 业务表归档 —— 把结束时间落在窗口内的流程实例整段复制到 {@code bpm_*_his}，
 * 并把「保留期之前」那一段已备份的数据从热表清理掉。
 *
 * <p><b>为什么要归档：</b>{@code bpm_ru_flow_instance} / {@code bpm_ru_task} / {@code bpm_ru_activity}
 * 的增长速度和审批量线性相关，而列表、待办、数据权限只看最近的数据。
 * 冷数据搬走之后主表体积可控，索引与查询计划都稳定。
 *
 * <p><b>两个时间窗，各干一件事：</b>
 * <ul>
 *   <li>备份窗口 {@code [windowStart, windowEnd)}：按 {@code end_time} 选中已结束的实例，
 *       连同任务 / 候选池 / 轨迹 / 日志<b>复制</b>进 {@code *_his}，<b>不删热表</b>；</li>
 *   <li>清理窗口：备份窗口整体往前推 {@code retentionDays} 天（默认 7）。
 *       取这段里历史表的 id、热表的 id，两边一致才按历史表的 id 删热表 ——
 *       所以热表始终保留最近一周，列表 / 待办 / 详情都还能正常查。</li>
 * </ul>
 * 举例：{@code 2026-11-30 02:00} 跑，备份 {@code [11-29, 11-30)}、清理 {@code [11-22, 11-23)}。
 *
 * <p><b>没有定时任务：</b>由 {@code ArchiveController} 的 HTTP 接口触发（运维脚本 / 平台任务
 * 平台用超级管理员身份调），每次只跑有限批数，没跑完的任务可以在列表里点「重跑」。
 */
public interface BpmArchiveService {

    /**
     * 备份 + 清理一个窗口。缺省窗口见 {@link ArchiveRunRequest}。
     *
     * @param request 可为 {@code null}（全部取默认）
     * @return 这次任务的流水；失败也返回（{@code status} 为失败态 + {@code errorMsg}），不抛异常
     */
    ArchiveRunResponse archive(ArchiveRunRequest request);

    /**
     * 重跑一个没成功的任务 —— 沿用它当时的那两个窗口，不按今天的位点重算。
     *
     * <p>复制幂等（{@code INSERT IGNORE} + {@code NOT EXISTS}），删除按历史表 id 也幂等，
     * 所以重跑只会补上没做完的部分。
     *
     * @param jobId 原任务 id
     * @throws com.tflow.web.exception.BizException 任务不存在 / 已清理成功 / 还在进行中
     */
    ArchiveRunResponse rerun(Long jobId);

    /**
     * 当前两个位点与下一次的窗口，前端「数据归档」面板用
     */
    ArchiveStatusResponse status();

    /**
     * 流水分页（最近的在前）
     */
    PageResponse<ArchiveRunResponse> pageJobs(ArchiveJobQuery query);

    /**
     * 单个实例归档 —— 流程结束事件（见 {@code FlowFinishArchiveListener}）触发的即时归档。
     *
     * <p>流程一结束就把实例连同任务 / 候选池 / 轨迹 / 日志复制进 {@code *_his}，
     * 这样「流程查询」按状态选表才有意义：查已结束的流程直接读历史表，
     * 不用等日终的窗口任务搬完。
     *
     * <p>幂等：复制都是 {@code INSERT IGNORE}，重复触发不会重复写。
     *
     * @param flowableInstanceId Flowable 的实例 id（不带 {@code PROC-} 前缀）
     * @return {@code true} = 这次真的复制了；{@code false} = 实例不存在 / 还没落成结束态 /
     *         已经复制过（这三种都不算错，日终任务会兜底）
     */
    boolean archiveFinishedInstance(String flowableInstanceId);

    /**
     * 备份位点：备份已完成的任务里最大的 {@code window_end}；从未归档过返回 {@code null}。
     *
     * <p>下一次归档从这个时间点往后接着搬。
     */
    Date archiveWatermark();

    /**
     * 清理位点：清理成功任务里最大的 {@code delete_end}；从未清理过返回 {@code null}。
     *
     * <p>它表示「热表里最早还剩到哪儿」：早于这个时间的数据热表里已经没有了。
     */
    Date queryBefore();
}
