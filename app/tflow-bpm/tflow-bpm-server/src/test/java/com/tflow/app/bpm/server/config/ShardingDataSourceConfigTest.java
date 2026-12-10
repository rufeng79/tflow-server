package com.tflow.app.bpm.server.config;

import com.tflow.app.bpm.server.support.sharding.ShardingTables;
import org.apache.shardingsphere.sharding.api.config.ShardingRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableReferenceRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.StandardShardingStrategyConfiguration;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 分片规则的装配结果。
 *
 * <p>真正建 DataSource 要连库，跑不了单测；但「少配一张表」「算法名写错」这类问题
 * 会等到启动才炸，所以这里把规则对象本身拆出来断言。
 */
class ShardingDataSourceConfigTest {

    private final ShardingRuleConfiguration rule =
            ShardingDataSourceConfig.shardingRule(new ShardingProperties());

    @Test
    void 十张表都配了分片规则() {
        Collection<String> logicTables = rule.getTables().stream()
                .map(ShardingTableRuleConfiguration::getLogicTable)
                .toList();

        assertEquals(10, logicTables.size(), logicTables.toString());
        assertTrue(logicTables.containsAll(ShardingTables.RU_TABLES), logicTables.toString());
        assertTrue(logicTables.containsAll(ShardingTables.HIS_TABLES), logicTables.toString());
    }

    @Test
    void 运行时表按租户取模三张() {
        ShardingTableRuleConfiguration task = tableOf(ShardingTables.RU_TASK);

        assertEquals("ds.bpm_ru_task_$->{0..2}", task.getActualDataNodes());
        StandardShardingStrategyConfiguration strategy =
                (StandardShardingStrategyConfiguration) task.getTableShardingStrategy();
        assertNotNull(strategy);
        assertEquals("tenant_id", strategy.getShardingColumn());
    }

    @Test
    void 历史表按季度分片且主表用结束时间当分片键() {
        ShardingTableRuleConfiguration instance = tableOf(ShardingTables.HIS_FLOW_INSTANCE);
        assertEquals("ds.bpm_his_flow_instance_$->{2024..2035}q$->{1..4}",
                instance.getActualDataNodes());
        assertEquals("end_time",
                ((StandardShardingStrategyConfiguration) instance.getTableShardingStrategy())
                        .getShardingColumn());

        // 子表自己没有「实例完成时间」，用归档时补的冗余列
        ShardingTableRuleConfiguration task = tableOf(ShardingTables.HIS_TASK);
        assertEquals("instance_complete_time",
                ((StandardShardingStrategyConfiguration) task.getTableShardingStrategy())
                        .getShardingColumn());
    }

    @Test
    void 五张运行时表绑成一组() {
        Collection<ShardingTableReferenceRuleConfiguration> groups = rule.getBindingTableGroups();

        assertEquals(1, groups.size());
        String reference = groups.iterator().next().getReference();
        for (String table : ShardingTables.RU_TABLES) {
            assertTrue(reference.contains(table), reference);
        }
    }

    @Test
    void 两个算法都注册了() {
        assertEquals(2, rule.getShardingAlgorithms().size());
        // 配置里按名字引用算法，名字写错会在启动时报「算法不存在」
        List<String> names = List.copyOf(rule.getShardingAlgorithms().keySet());
        assertTrue(names.contains("bpm_tenant_mod"), names.toString());
        assertTrue(names.contains("bpm_quarter"), names.toString());
    }

    private ShardingTableRuleConfiguration tableOf(String logicTable) {
        return rule.getTables().stream()
                .filter(table -> logicTable.equals(table.getLogicTable()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("没有配置这张表：" + logicTable));
    }
}
