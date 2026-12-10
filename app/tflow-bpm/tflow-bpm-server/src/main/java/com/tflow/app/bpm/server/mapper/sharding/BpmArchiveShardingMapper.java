package com.tflow.app.bpm.server.mapper.sharding;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.tflow.app.bpm.server.entity.BizActivity;
import com.tflow.app.bpm.server.entity.BizTask;
import com.tflow.app.bpm.server.entity.BizTaskCandidate;
import com.tflow.app.bpm.server.entity.BizTaskLog;
import com.tflow.app.bpm.server.entity.SysFlowInstance;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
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
public interface BpmArchiveShardingMapper extends BaseMapper<SysFlowInstance> {

    // ==================== 归档：复制进历史表 ====================

    /**
     * 窗口内已结束、且<b>还没进历史表</b>的实例 id —— 分批复制用
     *
     * <p>{@code NOT EXISTS} 是为了幂等：失败重跑同一窗口时，已经搬走的不会再被选中，
     * 所以不会出现「一直取到同一批、永远搬不完」。
     *
     * @param start 窗口起（含），按 {@code end_time} 判定
     * @param end   窗口止（不含）
     * @param limit 单批条数
     */
    @InterceptorIgnore(tenantLine = "true")
    List<Long> selectInstanceIdsInWindow(@Param("start") Date start,
                                         @Param("end") Date end,
                                         @Param("limit") int limit);

    /**
     * 窗口内还需要备份的实例总数 —— 条件与 {@link #selectInstanceIdsInWindow} 一致
     * （同样排除已进历史表的），用来在流水上记「需要备份的总数」
     */
    @InterceptorIgnore(tenantLine = "true")
    int countInstancesInWindow(@Param("start") Date start, @Param("end") Date end);

    /**
     * 实例 id → Flowable 实例 id（子表都按这个字符串关联）
     */
    @InterceptorIgnore(tenantLine = "true")
    List<String> selectProcInstIds(@Param("ids") Collection<Long> ids);

    /**
     * 按 Flowable 实例 id 取业务实例主键 —— 流程结束事件里只有 Flowable 的 id
     *
     * <p>热表里没有（已经被清理掉）时返回 {@code null}。
     */
    @InterceptorIgnore(tenantLine = "true")
    Long selectInstanceIdByFlowableId(@Param("flowableInstanceId") String flowableInstanceId);

    /**
     * 已结束（完成 / 撤销，且有结束时间）才返回 id，否则返回 {@code null}
     *
     * <p>流程结束事件是异步补的：镜像行还没落成结束态时不能复制 ——
     * 历史表靠 {@code INSERT IGNORE} 去重，一旦把「进行中」的版本复制进去，
     * 后面真正的结束态就再也盖不上了。
     */
    @InterceptorIgnore(tenantLine = "true")
    Long selectFinishedInstanceId(@Param("id") Long id);

    // ---------- 取完整行（供批量复制用） ----------

    /**
     * 按主键取实例整行 —— 历史表要写整行，光有 id 不够
     */
    @InterceptorIgnore(tenantLine = "true")
    List<SysFlowInstance> selectInstancesByIds(@Param("ids") Collection<Long> ids);

    @InterceptorIgnore(tenantLine = "true")
    List<BizTask> selectTasksByProcInstIds(@Param("procInstIds") Collection<String> procInstIds);

    /**
     * 任务主键 —— 候选池只认 {@code biz_task_id}，删候选得先拿到它
     */
    @InterceptorIgnore(tenantLine = "true")
    List<Long> selectTaskIdsByProcInstIds(@Param("procInstIds") Collection<String> procInstIds);

    @InterceptorIgnore(tenantLine = "true")
    List<BizTaskCandidate> selectCandidatesByTaskIds(@Param("taskIds") Collection<Long> taskIds);

    @InterceptorIgnore(tenantLine = "true")
    List<BizActivity> selectActivitiesByProcInstIds(@Param("procInstIds") Collection<String> procInstIds);

    @InterceptorIgnore(tenantLine = "true")
    List<BizTaskLog> selectTaskLogsByProcInstIds(@Param("procInstIds") Collection<String> procInstIds);

    // ---------- 写历史表（按每行的分片键路由） ----------

    /**
     * 批量写历史实例表。
     *
     * <p>{@code ON DUPLICATE KEY UPDATE ... = ...} 顶替原来的 {@code INSERT IGNORE}：
     * 失败重跑 / 重复触发时不会因为主键冲突整批失败，也不会把已归档的行改掉。
     */
    @InterceptorIgnore(tenantLine = "true")
    int insertInstanceHisBatch(@Param("list") List<SysFlowInstance> list);

    @InterceptorIgnore(tenantLine = "true")
    int insertTaskHisBatch(@Param("list") List<BizTask> list);

    @InterceptorIgnore(tenantLine = "true")
    int insertCandidateHisBatch(@Param("list") List<BizTaskCandidate> list);

    @InterceptorIgnore(tenantLine = "true")
    int insertActivityHisBatch(@Param("list") List<BizActivity> list);

    @InterceptorIgnore(tenantLine = "true")
    int insertTaskLogHisBatch(@Param("list") List<BizTaskLog> list);

    // ==================== 清理：按窗口比对后删热表 ====================

    /**
     * 删除窗口内、历史表里已归档的实例 id
     */
    @InterceptorIgnore(tenantLine = "true")
    List<Long> selectHisInstanceIdsInWindow(@Param("start") Date start, @Param("end") Date end);

    /**
     * 删除窗口内、热表里还留着的实例 id
     */
    @InterceptorIgnore(tenantLine = "true")
    List<Long> selectRuInstanceIdsInWindow(@Param("start") Date start, @Param("end") Date end);

    /**
     * 删热表：调用方已经比对过「热表里有、历史表里没有」为空，所以这里直接按 id / 实例 id 删。
     *
     * <p>分表之后不能再 JOIN 历史表删（跨分片规则的多表 DELETE 同样改写不了），
     * 改成单表条件删 —— ShardingSphere 会把语句广播到三张分表，各自按条件删自己那份。
     */
    @InterceptorIgnore(tenantLine = "true")
    int deleteInstancesByIds(@Param("ids") Collection<Long> ids);

    @InterceptorIgnore(tenantLine = "true")
    int deleteTasksByIds(@Param("ids") Collection<Long> ids);

    @InterceptorIgnore(tenantLine = "true")
    int deleteCandidatesByTaskIds(@Param("taskIds") Collection<Long> taskIds);

    @InterceptorIgnore(tenantLine = "true")
    int deleteActivitiesByProcInstIds(@Param("procInstIds") Collection<String> procInstIds);

    @InterceptorIgnore(tenantLine = "true")
    int deleteTaskLogsByProcInstIds(@Param("procInstIds") Collection<String> procInstIds);
}
