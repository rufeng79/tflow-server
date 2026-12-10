package com.tflow.app.bpm.server.support.sharding;

import org.apache.shardingsphere.sharding.api.sharding.standard.PreciseShardingValue;
import org.apache.shardingsphere.sharding.api.sharding.standard.RangeShardingValue;
import org.apache.shardingsphere.sharding.api.sharding.standard.StandardShardingAlgorithm;

import java.util.Collection;
import java.util.Properties;

/**
 * 运行时表（bpm_ru_*）的分片算法：按 {@code tenant_id} 取模。
 *
 * <p>三张分表的后缀是 {@code _0 / _1 / _2}，用 {@link Math#floorMod} 而不是 {@code %}：
 * 租户 id 理论上不会是负数，但把边界写死一点总比在深夜收到一条「路由不到表」强。
 *
 * <p>范围查询直接返回全部目标表：没有任何 SQL 会对租户 id 做区间筛选，
 * 真出现这种语句时广播一遍是正确结果，只是慢。
 *
 * <p>算法通过 SPI 注册（见 {@code META-INF/services}），配置里按 type 引用。
 */
public final class TenantModShardingAlgorithm implements StandardShardingAlgorithm<Comparable<?>> {

    /**
     * 配置里引用算法用的名字
     */
    public static final String TYPE = "BPM_TENANT_MOD";

    /**
     * 默认分三张表，可在 props 里用 modulus 覆盖
     */
    private int modulus = 3;

    @Override
    public void init(final Properties props) {
        String configured = props.getProperty("modulus");
        if (configured != null && !configured.isBlank()) {
            int parsed = Integer.parseInt(configured.trim());
            if (parsed > 0) {
                modulus = parsed;
            }
        }
    }

    @Override
    public String getType() {
        return TYPE;
    }

    @Override
    public String doSharding(final Collection<String> availableTargetNames,
                             final PreciseShardingValue<Comparable<?>> shardingValue) {
        // shardingsphere 解析 SQL 的时候，如果值在 Integer 范围内，会解析成 Integer.
        // org.apache.shardingsphere.sql.parser.statement.core.value.literal.impl.NumberLiteralValue.getBigInteger
        long tenantId = ((Number) shardingValue.getValue()).longValue();
        return ShardingSuffixes.pick(availableTargetNames, "_" + Math.floorMod(tenantId, (long) modulus));
    }

    @Override
    public Collection<String> doSharding(final Collection<String> availableTargetNames,
                                         final RangeShardingValue<Comparable<?>> shardingValue) {
        return availableTargetNames;
    }
}
