package com.tflow.app.bpm.server.support.sharding;

import java.util.List;

/**
 * 分表表名、分片键的唯一定义处。
 *
 * <p>配置类、归档搬移、「创建历史表」三处都用这里的常量，避免一边改表名、一边还在用旧名字。
 *
 * <p>表名分两类：
 * <ul>
 *   <li><b>bpm_ru_*</b>：运行时热表，按 {@code tenant_id} 取模分三张（{@code _0/_1/_2}）；</li>
 *   <li><b>bpm_his_*</b>：归档后的历史表，按完成时间每三个月一张（{@code _2026q4}）。</li>
 * </ul>
 *
 * <p>配置类里用这些名字当「逻辑表」，ShardingSphere 负责映射到物理表；
 * 归档这类批处理需要绕过分片路由时，用 {@link #ruTable} / {@link #hisTable} 直接算出物理名。
 */
public final class ShardingTables {

    private ShardingTables() {
    }

    /** RU 逻辑表（运行时热表） */
    public static final String RU_FLOW_INSTANCE = "bpm_ru_flow_instance";
    public static final String RU_TASK = "bpm_ru_task";
    public static final String RU_TASK_CANDIDATE = "bpm_ru_task_candidate";
    public static final String RU_ACTIVITY = "bpm_ru_activity";
    public static final String RU_TASK_LOG = "bpm_ru_task_log";

    /** HIS 逻辑表（历史表） */
    public static final String HIS_FLOW_INSTANCE = "bpm_his_flow_instance";
    public static final String HIS_TASK = "bpm_his_task";
    public static final String HIS_TASK_CANDIDATE = "bpm_his_task_candidate";
    public static final String HIS_ACTIVITY = "bpm_his_activity";
    public static final String HIS_TASK_LOG = "bpm_his_task_log";

    /** RU 分片键 */
    public static final String RU_SHARDING_COLUMN = "tenant_id";

    /**
     * HIS 主表的分片键。
     *
     * <p>流程查询的「结束时间区间」直接打在 {@code end_time} 上，用它当分片键才能精确路由；
     * 换成冗余列就得把 SQL 全改一遍，得不偿失。
     */
    public static final String HIS_INSTANCE_SHARDING_COLUMN = "end_time";

    /**
     * HIS 子表的分片键：归档时从实例带过来的完成时间冗余列。
     *
     * <p>子表自己没有「实例什么时候结束」这一列（任务表是 complete_time、候选池根本没有时间列），
     * 只能冗余一份，才能和主表落在同一个季度里。
     */
    public static final String HIS_SHARDING_COLUMN = "instance_complete_time";

    /** 五张 RU 表 */
    public static final List<String> RU_TABLES = List.of(
            RU_FLOW_INSTANCE, RU_TASK, RU_TASK_CANDIDATE, RU_ACTIVITY, RU_TASK_LOG);

    /** 五张 HIS 表 */
    public static final List<String> HIS_TABLES = List.of(
            HIS_FLOW_INSTANCE, HIS_TASK, HIS_TASK_CANDIDATE, HIS_ACTIVITY, HIS_TASK_LOG);

    /**
     * HIS 表的分片键。
     *
     * <p>主表用 {@code end_time}（查询条件就是它），其余四张用冗余列
     * {@code instance_complete_time}。
     */
    public static String hisShardingColumn(final String hisTable) {
        return HIS_FLOW_INSTANCE.equals(hisTable)
                ? HIS_INSTANCE_SHARDING_COLUMN
                : HIS_SHARDING_COLUMN;
    }

    /** RU 物理表名：{@code bpm_ru_task} + 租户分片下标 → {@code bpm_ru_task_1} */
    public static String ruTable(final String logicTable, final int shardIndex) {
        return logicTable + "_" + shardIndex;
    }

    /** HIS 物理表名：{@code bpm_his_task} + 季度后缀 → {@code bpm_his_task_2026q4} */
    public static String hisTable(final String logicTable, final String quarterSuffix) {
        return logicTable + quarterSuffix;
    }
}
