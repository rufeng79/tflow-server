package com.tflow.app.bpm.server.mapper;

import com.tflow.app.bpm.server.entity.BizTask;
import com.tflow.app.bpm.server.entity.BpmArchiveJob;
import com.tflow.app.bpm.server.entity.SysFlowInstance;
import com.tflow.app.bpm.server.support.archive.ArchiveTimes;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 归档 SQL 的形态。
 *
 * <p>XML 靠 {@code mapper-locations} 加载，语法或占位符写错会让应用起不来，
 * 这里不连库先解析一遍，并断言几条关键约定：
 * 备份只选「还没进历史表」的、删除一律以历史表为准、两边的窗口条件完全一致、
 * 位点只认备份 / 清理已经完成的那些行。
 */
class BpmArchiveMapperSqlTest {

    private static final String NS = "com.tflow.app.bpm.server.mapper.normal.BpmArchiveMapper";

    private static Configuration configuration;

    @BeforeAll
    static void parse() throws Exception {
        configuration = new Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        try (InputStream in = Resources.getResourceAsStream("mapper/BpmArchiveMapper.xml")) {
            new XMLMapperBuilder(in, configuration, "mapper/BpmArchiveMapper.xml",
                    configuration.getSqlFragments()).parse();
        }
    }

    @Test
    @DisplayName("按 end_time 左闭右开取窗口内已结束、且还没进历史表的实例")
    void selectsByEndTimeWindow() {
        String sql = sql(NS + ".selectInstanceIdsInWindow", Map.of(
                "start", time(2026, 11, 29, 0),
                "end", time(2026, 11, 30, 0),
                "limit", 500));

        assertTrue(sql.contains("FROM bpm_ru_flow_instance i"), sql);
        assertTrue(sql.contains("status IN (2, 3)"), sql);
        assertTrue(sql.contains("end_time &gt;= ?") || sql.contains("end_time >= ?"), sql);
        assertTrue(sql.contains("end_time &lt; ?") || sql.contains("end_time < ?"), sql);
        // 已经复制过的行不再被选中，否则失败重跑会一直取到同一批
        assertTrue(sql.contains("NOT EXISTS"), sql);
        assertTrue(sql.contains("FROM bpm_his_flow_instance h"), sql);
        assertTrue(sql.contains("h.id = i.id"), sql);
        // 历史表按季度分片：子查询里得带时间区间，否则每批都广播到全部季度表
        assertTrue(sql.contains("h.end_time"), sql);
        assertTrue(sql.contains("LIMIT ?"), sql);
    }

    @Test
    @DisplayName("需要备份的总数：条件与取 id 那段完全一致")
    void countsSamePredicateAsSelect() {
        String sql = sql(NS + ".countInstancesInWindow", Map.of(
                "start", time(2026, 11, 29, 0),
                "end", time(2026, 11, 30, 0)));

        assertTrue(sql.contains("COUNT(*)"), sql);
        assertTrue(sql.contains("FROM bpm_ru_flow_instance i"), sql);
        assertTrue(sql.contains("status IN (2, 3)"), sql);
        assertTrue(sql.contains("NOT EXISTS"), sql);
        assertTrue(sql.contains("h.end_time"), sql);
        assertTrue(!sql.contains("LIMIT"), "计数不能带 LIMIT");
    }

    @Test
    @DisplayName("删除窗口取历史表 id：条件与热表那段完全一致")
    void selectsHisIdsInDeleteWindow() {
        String sql = sql(NS + ".selectHisInstanceIdsInWindow", Map.of(
                "start", time(2026, 11, 22, 0),
                "end", time(2026, 11, 23, 0)));

        assertTrue(sql.contains("FROM bpm_his_flow_instance"), sql);
        assertTrue(sql.contains("status IN (2, 3)"), sql);
        assertTrue(sql.contains("end_time &gt;= ?") || sql.contains("end_time >= ?"), sql);
        assertTrue(sql.contains("end_time &lt; ?") || sql.contains("end_time < ?"), sql);
        assertTrue(!sql.contains("LIMIT"), "比对要拿全量 id，不能截断");
    }

    @Test
    @DisplayName("删除窗口取热表 id：与历史表那段同口径，用来判断两边对不对得上")
    void selectsHotIdsInDeleteWindow() {
        String sql = sql(NS + ".selectRuInstanceIdsInWindow", Map.of(
                "start", time(2026, 11, 22, 0),
                "end", time(2026, 11, 23, 0)));

        assertTrue(sql.contains("FROM bpm_ru_flow_instance"), sql);
        assertTrue(!sql.contains("_his"), sql);
        assertTrue(sql.contains("status IN (2, 3)"), sql);
        assertTrue(sql.contains("end_time &gt;= ?") || sql.contains("end_time >= ?"), sql);
    }

    @Test
    @DisplayName("删实例：按 id 单表删，分表之后不能再 JOIN 历史表")
    void deletesInstanceByIds() {
        String sql = sql(NS + ".deleteInstancesByIds", Map.of("ids", List.of(1L, 2L)));

        assertTrue(sql.contains("DELETE FROM bpm_ru_flow_instance"), sql);
        assertTrue(sql.contains("WHERE id IN ( ? , ? )"), sql);
        // 两张表分片规则不一样，跨规则的 JOIN 删除 ShardingSphere 改写不了
        assertTrue(!sql.contains("_his"), sql);
        assertTrue(!sql.contains("end_time"), "删除不能再看 end_time，否则会误删期间新产生的行");
    }

    @Test
    @DisplayName("删任务：按任务 id 单表删，候选池已经先按 biz_task_id 删过了")
    void deletesTaskByIds() {
        String sql = sql(NS + ".deleteTasksByIds", Map.of("ids", List.of(101L)));

        assertTrue(sql.contains("DELETE FROM bpm_ru_task"), sql);
        assertTrue(sql.contains("WHERE id IN ( ? )"), sql);
        assertTrue(!sql.contains("_his"), sql);
    }

    @Test
    @DisplayName("写历史表：显式列出分片列，主表用 end_time、子表用 instance_complete_time")
    void insertHisBatchCarriesShardingColumn() {
        SysFlowInstance row = new SysFlowInstance();
        row.setId(1L);
        String instanceSql = sql(NS + ".insertInstanceHisBatch", Map.of("list", List.of(row)));
        assertTrue(instanceSql.startsWith("INSERT IGNORE INTO bpm_his_flow_instance"), instanceSql);
        assertTrue(instanceSql.contains("instance_complete_time"), instanceSql);

        BizTask task = new BizTask();
        task.setId(101L);
        String taskSql = sql(NS + ".insertTaskHisBatch", Map.of("list", List.of(task)));
        assertTrue(taskSql.startsWith("INSERT IGNORE INTO bpm_his_task"), taskSql);
        assertTrue(taskSql.contains("instance_complete_time"), taskSql);
    }

    @Test
    @DisplayName("备份位点：备份已完成（1/4/5/6）的行才推进")
    void archiveWatermarkCoversBackupDone() {
        String sql = sql(NS + ".selectArchiveWatermark", Map.of());

        assertTrue(sql.contains("MAX(window_end)"), sql);
        // 2 备份未完成 / 3 备份失败 不能推进，否则没搬完的那部分永远补不上
        assertTrue(sql.contains("status IN (1, 4, 5, 6)"), sql);
        assertTrue(!sql.contains("has_more"), "未完成已经用状态表达，不再有 has_more");
    }

    @Test
    @DisplayName("查询切换位点：只有清理成功（4）的行才算")
    void deleteWatermarkOnlyCountsPurgeOk() {
        String sql = sql(NS + ".selectDeleteWatermark", Map.of());

        assertTrue(sql.contains("MAX(delete_end)"), sql);
        assertTrue(sql.contains("status = 4"), sql);
    }

    @Test
    @DisplayName("备份起点：同样只认备份已完成的行，取最小的 window_start")
    void archiveFloorIsMinWindowStart() {
        String sql = sql(NS + ".selectArchiveFloor", Map.of());

        assertTrue(sql.contains("MIN(window_start)"), sql);
        assertTrue(sql.contains("status IN (1, 4, 5, 6)"), sql);
    }

    @Test
    @DisplayName("任务流水插入回填自增 id，并记下两个窗口与四个计数")
    void insertJobReturnsGeneratedKey() {
        BpmArchiveJob job = job();
        job.setStatus(BpmArchiveJob.STATUS_RUNNING);

        MappedStatement statement = configuration.getMappedStatement(NS + ".insertJob");
        assertTrue(statement.getKeyProperties() != null
                && statement.getKeyProperties().length > 0, "要回填 job.id，后续 updateJob 才有主键");

        String sql = sql(NS + ".insertJob", job);
        assertTrue(sql.contains("INSERT INTO bpm_archive_job"), sql);
        assertTrue(sql.contains("delete_start"), sql);
        assertTrue(sql.contains("delete_end"), sql);
        assertTrue(sql.contains("archive_total"), sql);
        assertTrue(sql.contains("archive_pending"), sql);
        assertTrue(sql.contains("purge_total"), sql);
        assertTrue(sql.contains("purge_pending"), sql);
    }

    @Test
    @DisplayName("收尾更新：状态、四个计数、结束时间一起写")
    void updateJobWritesStatusAndCounters() {
        String sql = sql(NS + ".updateJob", job());

        assertTrue(sql.contains("SET instance_count"), sql);
        assertTrue(sql.contains("archive_pending"), sql);
        assertTrue(sql.contains("purge_pending"), sql);
        assertTrue(sql.contains("status"), sql);
        assertTrue(sql.contains("finish_at"), sql);
        assertTrue(sql.contains("WHERE id = ?"), sql);
    }

    @Test
    @DisplayName("流水分页：可选条件按状态 / 备份窗口夹逼，按 id 倒序")
    void selectJobPageFilters() {
        Map<String, Object> params = new HashMap<>();
        params.put("status", 2);
        params.put("windowStartFrom", time(2026, 11, 1, 0));
        params.put("windowEndTo", time(2026, 11, 30, 0));
        params.put("offset", 0);
        params.put("size", 10);
        String sql = sql(NS + ".selectJobPage", params);

        assertTrue(sql.contains("FROM bpm_archive_job"), sql);
        assertTrue(sql.contains("status = ?"), sql);
        assertTrue(sql.contains("window_start &gt;= ?") || sql.contains("window_start >= ?"), sql);
        assertTrue(sql.contains("window_end &lt;= ?") || sql.contains("window_end <= ?"), sql);
        assertTrue(sql.contains("ORDER BY id DESC"), sql);
        assertTrue(sql.contains("LIMIT ?"), sql);

        // 不传筛选条件时不该留下悬空的 AND
        Map<String, Object> bare = new HashMap<>();
        bare.put("offset", 0);
        bare.put("size", 10);
        String plain = sql(NS + ".selectJobPage", bare);
        assertTrue(!plain.contains("WHERE AND"), plain);
        assertTrue(!plain.contains("status = ?"), plain);
    }

    @Test
    @DisplayName("按 id 取一行：重跑要还原当时的两个窗口")
    void selectJobById() {
        String sql = sql(NS + ".selectJobById", Map.of("id", 1L));

        assertTrue(sql.contains("FROM bpm_archive_job"), sql);
        assertTrue(sql.contains("WHERE id = ?"), sql);
    }

    private String sql(String statementId, Object params) {
        MappedStatement statement = configuration.getMappedStatement(statementId);
        BoundSql boundSql = statement.getBoundSql(params);
        return boundSql.getSql().replaceAll("\\s+", " ");
    }

    private static BpmArchiveJob job() {
        BpmArchiveJob job = new BpmArchiveJob();
        job.setId(1L);
        job.setWindowStart(time(2026, 11, 29, 0));
        job.setWindowEnd(time(2026, 11, 30, 0));
        job.setDeleteStart(time(2026, 11, 22, 0));
        job.setDeleteEnd(time(2026, 11, 23, 0));
        job.setInstanceCount(0);
        job.setDeletedCount(0);
        job.setArchiveTotal(10);
        job.setArchivePending(10);
        job.setPurgeTotal(0);
        job.setPurgePending(0);
        job.setStatus(BpmArchiveJob.STATUS_PURGE_OK);
        job.setStartAt(new Date());
        return job;
    }

    private static Date time(int year, int month, int day, int hour) {
        return ArchiveTimes.toDate(LocalDateTime.of(year, month, day, hour, 0));
    }
}
