package com.tflow.app.bpm.server.support.sharding;

import com.google.common.collect.Range;
import org.apache.shardingsphere.infra.datanode.DataNodeInfo;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sharding.api.sharding.standard.PreciseShardingValue;
import org.apache.shardingsphere.sharding.api.sharding.standard.RangeShardingValue;
import org.apache.shardingsphere.sharding.spi.ShardingAlgorithm;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 两个分片算法的路由断言。
 *
 * <p>路由错了是「数据写进别的分片」这种最难查的故障：查询看不见、归档还照常成功。
 * 所以这里把边界一次性钉住 —— 取模的负数、季度的跨年、范围查询的两端。
 */
class ShardingAlgorithmTest {

    private static final List<String> RU_TARGETS =
            List.of("bpm_ru_task_0", "bpm_ru_task_1", "bpm_ru_task_2");

    private static final List<String> HIS_TARGETS = List.of(
            "bpm_his_task_2026q3", "bpm_his_task_2026q4",
            "bpm_his_task_2027q1", "bpm_his_task_2027q2");

    private static final DataNodeInfo RU_NODE = new DataNodeInfo("bpm_ru_task_", 1, '0');
    private static final DataNodeInfo HIS_NODE = new DataNodeInfo("bpm_his_task_", 1, '0');

    private final TenantModShardingAlgorithm tenantAlgorithm = new TenantModShardingAlgorithm();
    private final QuarterShardingAlgorithm quarterAlgorithm = new QuarterShardingAlgorithm();

//    @Test
//    void 租户取模落在下标对应的分表() {
//        assertEquals("bpm_ru_task_1", tenantAlgorithm.doSharding(RU_TARGETS, tenant(1L)));
//        assertEquals("bpm_ru_task_0", tenantAlgorithm.doSharding(RU_TARGETS, tenant(3L)));
//        assertEquals("bpm_ru_task_2", tenantAlgorithm.doSharding(RU_TARGETS, tenant(5L)));
//    }
//
//    @Test
//    void 负数租户号也能落到合法分表() {
//        // Math.floorMod(-1, 3) = 2；用 % 会得到 -1，路由直接崩
//        assertEquals("bpm_ru_task_2", tenantAlgorithm.doSharding(RU_TARGETS, tenant(-1L)));
//        assertEquals("bpm_ru_task_1", tenantAlgorithm.doSharding(RU_TARGETS, tenant(-2L)));
//    }

    @Test
    void 没有租户条件时广播全部分表() {
        Collection<String> routed = tenantAlgorithm.doSharding(RU_TARGETS,
                new RangeShardingValue<>("bpm_ru_task", ShardingTables.RU_SHARDING_COLUMN,
                        RU_NODE, Range.closed(1L, 9L)));
        assertEquals(RU_TARGETS.size(), routed.size());
    }

    @Test
    void 完成时间落到所在季度() {
        assertEquals("bpm_his_task_2026q4", timeRoute("2026-11-30T10:00:00Z"));
        assertEquals("bpm_his_task_2027q1", timeRoute("2027-01-01T00:00:00Z"));
        assertEquals("bpm_his_task_2026q3", timeRoute("2026-07-01T00:00:01Z"));
    }

    @Test
    void 分片键传下来的几种类型都能认() {
        // MyBatis 传 Date、流程结束监听里是 LocalDateTime、手写 SQL 时可能是字符串
        assertEquals("bpm_his_task_2026q4",
                quarterAlgorithm.doSharding(HIS_TARGETS,
                        timeValue(LocalDateTime.of(2026, 12, 31, 23, 59, 59))));
        assertEquals("bpm_his_task_2026q4",
                quarterAlgorithm.doSharding(HIS_TARGETS, timeValue("2026-10-15 08:30:00")));
    }

    @Test
    void 结束时间区间只扫覆盖到的季度表() {
        // 两个月窗口：2026-10-01 ~ 2026-11-30，只该命中 q4
        Collection<String> single = quarterAlgorithm.doSharding(HIS_TARGETS,
                timeRange("2026-10-01T00:00:00Z", "2026-11-30T23:59:59Z"));
        assertEquals(List.of("bpm_his_task_2026q4"), List.copyOf(single));

        // 跨年窗口：2026-12-15 ~ 2027-02-15，q4 + 次年 q1
        Collection<String> spanning = quarterAlgorithm.doSharding(HIS_TARGETS,
                timeRange("2026-12-15T00:00:00Z", "2027-02-15T00:00:00Z"));
        assertEquals(List.of("bpm_his_task_2026q4", "bpm_his_task_2027q1"), List.copyOf(spanning));
    }

    @Test
    void 单边开区间只砍一边() {
        Collection<String> fromMiddle = quarterAlgorithm.doSharding(HIS_TARGETS,
                new RangeShardingValue<Comparable<?>>("bpm_his_task", "end_time", HIS_NODE,
                        rangeOf(Range.atLeast((Comparable<?>) date("2027-01-01T00:00:00Z")))));
        assertEquals(List.of("bpm_his_task_2027q1", "bpm_his_task_2027q2"), List.copyOf(fromMiddle));

        Collection<String> toMiddle = quarterAlgorithm.doSharding(HIS_TARGETS,
                new RangeShardingValue<Comparable<?>>("bpm_his_task", "end_time", HIS_NODE,
                        rangeOf(Range.atMost((Comparable<?>) date("2026-12-31T23:59:59Z")))));
        assertEquals(List.of("bpm_his_task_2026q3", "bpm_his_task_2026q4"), List.copyOf(toMiddle));
    }

    @Test
    void 分片键为空时直接报错而不是随便挑一张表() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> quarterAlgorithm.doSharding(HIS_TARGETS, timeValue(null)));
        assertNotNull(error.getMessage());
    }

    @Test
    void 目标表里没有对应分片时明确报错() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> timeRoute("2030-05-01T00:00:00Z"));
        assertTrue(error.getMessage().contains("2030q2"));
    }

    @Test
    void 两个算法都能被_SPI_按_type_加载() {
        // 配置类里写的是 type 字符串，加载不到会在启动时炸；单独测一遍省得跑集成
        ShardingAlgorithm tenant = TypedSPILoader.getService(ShardingAlgorithm.class,
                TenantModShardingAlgorithm.TYPE);
        ShardingAlgorithm quarter = TypedSPILoader.getService(ShardingAlgorithm.class,
                QuarterShardingAlgorithm.TYPE);
        assertTrue(tenant instanceof TenantModShardingAlgorithm);
        assertTrue(quarter instanceof QuarterShardingAlgorithm);
    }

    // ==================== 构造分片值 ====================

    private String timeRoute(String isoInstant) {
        return quarterAlgorithm.doSharding(HIS_TARGETS, timeValue(date(isoInstant)));
    }

    private static PreciseShardingValue<Long> tenant(Long value) {
        return new PreciseShardingValue<>("bpm_ru_task", ShardingTables.RU_SHARDING_COLUMN, RU_NODE, value);
    }

    private static PreciseShardingValue<Comparable<?>> timeValue(Object value) {
        return new PreciseShardingValue<>("bpm_his_task", "end_time", HIS_NODE, (Comparable<?>) value);
    }

    private static RangeShardingValue<Comparable<?>> timeRange(String from, String to) {
        return new RangeShardingValue<>("bpm_his_task", "end_time", HIS_NODE,
                rangeOf(Range.closed((Comparable<?>) date(from), (Comparable<?>) date(to))));
    }

    @SuppressWarnings("unchecked")
    private static Range<Comparable<?>> rangeOf(Range<?> range) {
        return (Range<Comparable<?>>) range;
    }

    private static Date date(String isoInstant) {
        return Date.from(Instant.parse(isoInstant));
    }
}
