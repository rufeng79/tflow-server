package com.tflow.app.bpm.server.support.sharding;

import com.google.common.collect.Range;
import org.apache.shardingsphere.sharding.api.sharding.standard.PreciseShardingValue;
import org.apache.shardingsphere.sharding.api.sharding.standard.RangeShardingValue;
import org.apache.shardingsphere.sharding.api.sharding.standard.StandardShardingAlgorithm;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Properties;

/**
 * 历史表（bpm_his_*）的分片算法：按完成时间每三个月一张表。
 *
 * <p>后缀是 {@code _2026q4} 这种「年 + 季度」，所以一个季度正好一张表。
 * 分片键有两处用：
 * <ul>
 *   <li>主表 {@code bpm_his_flow_instance} 用 {@code end_time} —— 流程查询的
 *       「结束时间区间」条件就是打在它上面，能精确定位到 1~2 张季度表；</li>
 *   <li>四张子表用 {@code instance_complete_time}（归档时从实例带过来的冗余列），
 *       保证子表和主表落在同一个季度里，按实例聚合不用跨片。</li>
 * </ul>
 *
 * <p><b>时间一律按 UTC 折算</b>：数据源的连接串开着
 * {@code connectionTimeZone=UTC&preserveInstants=true}，写进去的 {@link Date}
 * 在库里就是 UTC。这里跟着用 UTC，否则同一个实例在夏令时/跨时区的边界上
 * 会被算进相邻的两个季度。
 *
 * <p>范围查询（{@code end_time >= ? AND end_time <= ?}）会命中区间覆盖到的所有季度表：
 * 两个月最多跨两个季度，加上前后各留一点，实际命中 2~3 张。
 */
public final class QuarterShardingAlgorithm implements StandardShardingAlgorithm<Comparable<?>> {

    /** 配置里引用算法用的名字 */
    public static final String TYPE = "BPM_QUARTER";

    @Override
    public void init(final Properties props) {
        // 季度长度是固定的，没有可调的参数
    }

    @Override
    public String getType() {
        return TYPE;
    }

    @Override
    public String doSharding(final Collection<String> availableTargetNames,
                             final PreciseShardingValue<Comparable<?>> shardingValue) {
        int quarterIndex = quarterIndexOf(shardingValue.getValue());
        return ShardingSuffixes.pick(availableTargetNames, ShardingSuffixes.suffixOf(quarterIndex));
    }

    @Override
    public Collection<String> doSharding(final Collection<String> availableTargetNames,
                                         final RangeShardingValue<Comparable<?>> shardingValue) {
        Range<Comparable<?>> range = shardingValue.getValueRange();
        Integer from = range.hasLowerBound() ? quarterIndexOf(range.lowerEndpoint()) : null;
        Integer to = range.hasUpperBound() ? quarterIndexOf(range.upperEndpoint()) : null;

        List<String> matched = new ArrayList<>();
        for (String name : ShardingSuffixes.sortedByQuarter(availableTargetNames)) {
            Integer index = ShardingSuffixes.quarterIndexOf(name);
            if (index == null) {
                // 后缀不是季度格式的表（理论上不会有）宁可不选中，也不扩大扫描范围
                continue;
            }
            if (from != null && index < from) {
                continue;
            }
            if (to != null && index > to) {
                continue;
            }
            matched.add(name);
        }
        return matched;
    }

    /**
     * 把分片键折算成季度序号（{@code 2026 * 4 + 3}）。
     *
     * <p>JDBC 驱动、MyBatis、ShardingSphere 三层之间传下来的可能是
     * {@link Date}、{@link LocalDateTime}、{@link LocalDate} 或字符串，
     * 统一按 UTC 落到 {@link LocalDate} 再算季度。
     */
    private static int quarterIndexOf(final Object value) {
        LocalDate date = toLocalDate(value);
        if (date == null) {
            throw new IllegalArgumentException(
                    "分片键为空或类型不支持，无法定位季度表：" + value);
        }
        return ShardingSuffixes.toQuarterIndex(date.getYear(), (date.getMonthValue() - 1) / 3 + 1);
    }

    /**
     * 把分片键折算成 {@link LocalDate}（UTC）。
     *
     * <p>分片算法自己用，归档 / 建表那边也要按同一个口径判断「落在哪个季度」，
     * 所以公开出来 —— 两处口径不一致的话，写进去的季度和建出来的季度会对不上。
     */
    public static LocalDate toLocalDate(final Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDate localDate) {
            return localDate;
        }
        if (value instanceof LocalDateTime localDateTime) {
            return localDateTime.toLocalDate();
        }
        if (value instanceof Date date) {
            return Instant.ofEpochMilli(date.getTime()).atZone(ZoneOffset.UTC).toLocalDate();
        }
        if (value instanceof Instant instant) {
            return instant.atZone(ZoneOffset.UTC).toLocalDate();
        }
        String text = value.toString().trim();
        if (text.length() >= 10) {
            try {
                return LocalDate.parse(text.substring(0, 10));
            } catch (RuntimeException ignored) {
                try {
                    return LocalDateTime.parse(text.replace(' ', 'T')).toLocalDate();
                } catch (RuntimeException ignoredAgain) {
                    return null;
                }
            }
        }
        return null;
    }

    /** 供「创建历史表」按时间点算表名用 */
    public static String tableSuffixOf(final LocalDate date) {
        return ShardingSuffixes.suffixOf(
                ShardingSuffixes.toQuarterIndex(date.getYear(), (date.getMonthValue() - 1) / 3 + 1));
    }
}
