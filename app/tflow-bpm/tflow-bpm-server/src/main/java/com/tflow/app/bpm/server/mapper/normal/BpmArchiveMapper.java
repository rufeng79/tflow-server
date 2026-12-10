package com.tflow.app.bpm.server.mapper.normal;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.tflow.app.bpm.server.entity.BpmArchiveJob;
import com.tflow.app.bpm.server.entity.SysFlowInstance;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

/**
 * 归档相关 SQL（{@code bpm_ru_* → bpm_his_*}）。
 *
 * <p><b>为什么继承 {@link BaseMapper}：</b>{@code MyBatisConfig} 的
 * {@code @MapperScan(markerInterface = BaseMapper.class)} 只扫 BaseMapper 的子接口，
 * 纯自定义的接口不会被注册成 Bean。这里不打算用它的 CRUD，继承只为被扫到。
 *
 * <p><b>为什么全部 {@code @InterceptorIgnore}：</b>归档是平台级操作（一次搬所有租户），
 * 触发它的 HTTP 请求里虽然有租户上下文，但搬的是全库数据；子查询 / JOIN 出来的表
 * 也会被逐个追加 tenant_id 条件，与其逐条对齐不如整体绕开。
 *
 * <p><b>为什么不用 {@code INSERT ... SELECT}：</b>源表是 {@code bpm_ru_*}
 * （按 tenant_id 分三张）、目标是 {@code bpm_his_*}（按完成时间分季度），
 * 两张表的分片规则不一样，ShardingSphere 改写不了这种跨规则的 {@code INSERT ... SELECT}。
 * 所以改成「先查成对象 → 补上分片时间 → 按行批量写」，路由按每行的分片键走，
 * 一批里混了两个季度的数据也能落到各自的表。
 *
 * <p><b>时间参数一律 {@link Date}</b>（与实体、接口同口径），窗口运算在 service 里做。
 */
@Mapper
public interface BpmArchiveMapper extends BaseMapper<SysFlowInstance> {

    // ==================== 任务流水 ====================

    /**
     * 开始一笔任务流水，回填自增 id
     */
    @InterceptorIgnore(tenantLine = "true")
    int insertJob(BpmArchiveJob job);

    /**
     * 收尾（成功 / 失败都走这里）
     */
    @InterceptorIgnore(tenantLine = "true")
    int updateJob(BpmArchiveJob job);

    @InterceptorIgnore(tenantLine = "true")
    List<BpmArchiveJob> selectRecentJobs(@Param("limit") int limit);

    /**
     * 按主键取一行 —— 重跑时用来还原当时的两个窗口
     */
    @InterceptorIgnore(tenantLine = "true")
    BpmArchiveJob selectJobById(@Param("id") Long id);

    /**
     * 流水分页：状态 / 备份窗口区间都可选，默认按 id 倒序（最近的在前）
     */
    @InterceptorIgnore(tenantLine = "true")
    List<BpmArchiveJob> selectJobPage(@Param("status") Integer status,
                                      @Param("windowStartFrom") Date windowStartFrom,
                                      @Param("windowEndTo") Date windowEndTo,
                                      @Param("offset") int offset,
                                      @Param("size") int size);

    /**
     * 与 {@link #selectJobPage} 同一套筛选条件
     */
    @InterceptorIgnore(tenantLine = "true")
    long countJobs(@Param("status") Integer status,
                   @Param("windowStartFrom") Date windowStartFrom,
                   @Param("windowEndTo") Date windowEndTo);

    /**
     * 归档位点：跑完整的成功任务里最大的 {@code window_end}；没有返回 {@code null}
     */
    @InterceptorIgnore(tenantLine = "true")
    Date selectArchiveWatermark();

    /**
     * 归档起点：跑完整的成功任务里最小的 {@code window_start}；没有返回 {@code null}。
     *
     * <p>清理阶段用它兜底 —— 比它还早的数据从来没被归档过，删了就没有副本了，
     * 所以首次上线（或只回补了最近几天）时，一周前那一段不会被清掉。
     */
    @InterceptorIgnore(tenantLine = "true")
    Date selectArchiveFloor();

    /**
     * 查询切换位点：跑完整的成功任务里最大的 {@code delete_end}；没有返回 {@code null}
     */
    @InterceptorIgnore(tenantLine = "true")
    Date selectDeleteWatermark();
}
