package com.tflow.app.bpm.server.service.impl;

import com.tflow.app.bpm.server.dto.HisTableCreateResponse;
import com.tflow.app.bpm.server.support.sharding.QuarterShardingAlgorithm;
import com.tflow.app.bpm.server.support.sharding.ShardingTables;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 历史表（{@code bpm_his_*}）的季度分表维护。
 *
 * <p>HIS 表按完成时间每三个月一张，表名带着季度（{@code bpm_his_task_2026q4}）。
 * ShardingSphere 只会把逻辑表映射到这些物理表，<b>不会帮你建表</b> ——
 * 路由到一张不存在的表就是一条 SQL 报错。所以要有两个入口：
 * <ul>
 *   <li><b>归档前自动补</b>：{@link #ensureQuarter} 在写入前确保目标季度的五张表都在，
 *       跨季度那天不至于把归档卡住；</li>
 *   <li><b>页面上的「创建历史表」</b>：{@link #createNextQuarters} 主动往后铺几个季度，
 *       免得等到下个季度第一天出问题才发现。</li>
 * </ul>
 *
 * <p>模板表是旧的 {@code bpm_flow_instance_his} 这一套（结构与新表完全一致，
 * 分片列已在 changelog-1.3 补上）。用模板 + {@code CREATE TABLE ... LIKE} 建表，
 * 主表加列时不用回来改这里。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HisTableService {

    /** 一次最多往后铺多少个季度（十年），防止有人传个 9999 把库建满 */
    private static final int MAX_QUARTERS = 40;

    private static final int DEFAULT_QUARTERS = 4;

    private final JdbcTemplate jdbcTemplate;

    /**
     * 已经在库里确认过的表。
     *
     * <p>归档是分批跑的，同一批几百个实例大多落在同一个季度，每次都去
     * {@code information_schema} 问一遍太浪费；建表本身是幂等的，缓存只用来省查询。
     */
    private final Set<String> knownTables = ConcurrentHashMap.newKeySet();

    /**
     * 确保某个时间点落在的季度、五张历史表都存在。
     *
     * <p>归档写历史表之前调用：目标季度表不存在时先建出来，再写。
     */
    public void ensureQuarter(final Date completeTime) {
        LocalDate date = QuarterShardingAlgorithm.toLocalDate(completeTime);
        if (date == null) {
            return;
        }
        createForQuarter(QuarterShardingAlgorithm.tableSuffixOf(date), new HisTableCreateResponse());
    }

    /**
     * 从当前季度开始往后建 {@code quarters} 个季度的表。
     *
     * @param quarters 含当前季度一共几个，可空（默认 4 个 = 一年），上限 40
     */
    public HisTableCreateResponse createNextQuarters(final Integer quarters) {
        int count = quarters == null ? DEFAULT_QUARTERS : quarters;
        if (count <= 0) {
            count = DEFAULT_QUARTERS;
        }
        if (count > MAX_QUARTERS) {
            count = MAX_QUARTERS;
        }

        HisTableCreateResponse response = new HisTableCreateResponse();
        LocalDate today = LocalDate.now();
        for (int i = 0; i < count; i++) {
            // 每个季度往后挪三个月，正好落进下一个季度
            createForQuarter(QuarterShardingAlgorithm.tableSuffixOf(today.plusMonths(3L * i)), response);
        }
        if (!response.getCreated().isEmpty()) {
            log.info("已创建历史分表 {} 张：{}", response.getCreated().size(), response.getCreated());
        }
        return response;
    }

    /**
     * 建一个季度的五张表，幂等的。
     *
     * @param quarterSuffix 形如 {@code _2026q4}
     */
    private void createForQuarter(final String quarterSuffix, final HisTableCreateResponse response) {
        List<String> pending = new ArrayList<>(ShardingTables.HIS_TABLES.size());
        for (String logicTable : ShardingTables.HIS_TABLES) {
            String table = ShardingTables.hisTable(logicTable, quarterSuffix);
            if (knownTables.contains(table) || exists(table)) {
                knownTables.add(table);
                if (response != null) {
                    response.getExisting().add(table);
                }
                continue;
            }
            pending.add(table);
        }
        for (String table : pending) {
            jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS " + table + " LIKE " + templateOf(table));
            knownTables.add(table);
            if (response != null) {
                response.getCreated().add(table);
            }
        }
    }

    /** 表在不在：问 information_schema，别用 SHOW TABLES（会被当成需要归并的语句） */
    private boolean exists(final String table) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables "
                        + "WHERE table_schema = DATABASE() AND table_name = ?",
                Integer.class, table);
        return count != null && count > 0;
    }

    /**
     * 物理分表 → 模板表：{@code bpm_his_task_2026q4} → {@code bpm_task_his}。
     *
     * <p>表格结构完全一致（分片列在模板上就有了），所以建表不用维护第二份字段清单。
     */
    private static String templateOf(final String hisTable) {
        String quarterSuffix = hisTable.substring(hisTable.lastIndexOf('_'));
        String logicTable = hisTable.substring(0, hisTable.length() - quarterSuffix.length());
        return "bpm_" + logicTable.substring("bpm_his_".length()) + "_his";
    }
}
