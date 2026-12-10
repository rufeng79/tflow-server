package com.tflow.app.bpm.server.mapper;

import com.tflow.app.bpm.server.dto.InstanceListQuery;
import com.tflow.app.bpm.server.entity.BizTask;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 流程查询列表的 SQL 形态 —— 直接解析 mapper XML 拿到最终 SQL，不需要连库。
 *
 * <p>关注两件事：大数据量下的写法（EXISTS 而不是先捞 id 再 IN）、
 * 以及用户输入只当参数绑定，绝不拼进 SQL。
 */
class SysFlowInstanceMapperSqlTest {

    private static final String STATEMENT =
            "com.tflow.app.bpm.server.mapper.sharding.SysFlowInstanceMapper.selectPermittedPage";

    private static Configuration configuration;

    @BeforeAll
    static void parseMapperXml() throws Exception {
        configuration = new Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        try (InputStream in = Resources.getResourceAsStream("mapper/SysFlowInstanceMapper.xml")) {
            new XMLMapperBuilder(in, configuration, "mapper/SysFlowInstanceMapper.xml",
                    configuration.getSqlFragments()).parse();
        }
    }

    @Test
    @DisplayName("不传任何条件时 SQL 仍然合法")
    void rendersWithoutConditions() {
        String sql = sqlOf(new InstanceListQuery());

        assertTrue(sql.contains("FROM bpm_ru_flow_instance i"), sql);
        assertFalse(sql.contains("WHERE"), sql);
        assertTrue(sql.endsWith("ORDER BY i.start_time DESC"), sql);
    }

    @Test
    @DisplayName("当前处理人筛选是 EXISTS 子查询，不是先捞 id 再 IN")
    void assigneeFilterUsesExists() {
        InstanceListQuery query = new InstanceListQuery();
        query.setAssigneeName("张三");

        String sql = sqlOf(query);
        assertTrue(sql.contains("EXISTS"), sql);
        assertFalse(sql.contains("flowable_instance_id IN"), sql);
        // 子查询和主表用同一个 tenant_id，租户拦截器不会进子查询
        assertTrue(sql.contains("bt.tenant_id = i.tenant_id"), sql);
        assertTrue(sql.contains("bt.assignee LIKE CONCAT('%', ?, '%')"), sql);
    }

    @Test
    @DisplayName("用户输入只走参数占位，不拼进 SQL")
    void bindsUserInput() {
        InstanceListQuery query = new InstanceListQuery();
        query.setAssigneeName("x%' OR 1=1 --");

        String sql = sqlOf(query);
        assertFalse(sql.contains("OR 1=1"), sql);
        assertFalse(sql.contains("x%"), sql);
        assertTrue(sql.contains("bt.assignee LIKE CONCAT('%', ?, '%')"), sql);
    }

    @Test
    @DisplayName("运行中的任务状态来自实体常量")
    void usesTaskStatusConstants() {
        InstanceListQuery query = new InstanceListQuery();
        query.setAssigneeName("张三");

        BoundSql boundSql = boundSql(query);
        List<String> statuses = boundSql.getParameterMappings().stream()
                .filter(mapping -> mapping.getProperty().contains("taskStatus"))
                .map(mapping -> String.valueOf(boundSql.getAdditionalParameter(mapping.getProperty())))
                .toList();

        assertTrue(statuses.contains(String.valueOf(BizTask.STATUS_PENDING)), statuses.toString());
        assertTrue(statuses.contains(String.valueOf(BizTask.STATUS_PROCESSING)), statuses.toString());
    }

    @Test
    @DisplayName("状态多选：每个状态落地成自己的 status + result 组合条件")
    void rendersStatusConditions() {
        // 已完成：结束且没有驳回 / 撤销
        InstanceListQuery completed = new InstanceListQuery();
        completed.setStatusFiltered(true);
        completed.setIncludeCompleted(true);
        String completedSql = sqlOf(completed);
        assertTrue(completedSql.contains("i.status = 2"), completedSql);
        assertTrue(completedSql.contains("i.result IS NULL OR i.result NOT IN ('reject', 'cancel')"),
                completedSql);
        assertFalse(completedSql.contains("i.status = 1"), completedSql);

        InstanceListQuery rejected = new InstanceListQuery();
        rejected.setStatusFiltered(true);
        rejected.setIncludeRejected(true);
        assertTrue(sqlOf(rejected).contains("i.result = 'reject'"));

        // 进行中：只看 status，不带 result 条件
        InstanceListQuery running = new InstanceListQuery();
        running.setStatusFiltered(true);
        running.setIncludeRunning(true);
        String runningSql = sqlOf(running);
        assertTrue(runningSql.contains("i.status = 1"), runningSql);
        assertFalse(runningSql.contains("result"), runningSql);
    }

    @Test
    @DisplayName("多选多个状态时 OR 起来，且以 1 = 0 打底")
    void rendersMultipleStatusesAsOr() {
        InstanceListQuery query = new InstanceListQuery();
        query.setStatusFiltered(true);
        query.setIncludeCompleted(true);
        query.setIncludeRejected(true);
        query.setIncludeCancelled(true);

        String sql = sqlOf(query);

        assertTrue(sql.contains("1 = 0"), sql);
        assertTrue(sql.contains("OR"), sql);
        assertTrue(sql.contains("i.status = 2"), sql);
        assertTrue(sql.contains("i.status = 3"), sql);
    }

    @Test
    @DisplayName("一个状态都没选时 SQL 返回空，不会悄悄变成查全部")
    void rendersEmptyResultWhenNoStatusSelected() {
        InstanceListQuery query = new InstanceListQuery();
        query.setStatusFiltered(true);

        String sql = sqlOf(query);

        assertTrue(sql.contains("( 1 = 0 )"), sql);
        assertFalse(sql.contains("i.status"), sql);
    }

    @Test
    @DisplayName("结束时间区间落在 end_time 上，与发起时间是两段独立条件")
    void rendersEndTimeWindow() {
        InstanceListQuery query = new InstanceListQuery();
        query.setStatusFiltered(true);
        query.setIncludeCompleted(true);
        query.setEndTimeFrom(Date.from(Instant.parse("2026-11-01T00:00:00Z")));
        query.setEndTimeTo(Date.from(Instant.parse("2026-11-30T23:59:59Z")));

        String sql = sqlOf(query);

        assertTrue(sql.contains("i.end_time >= ?"), sql);
        assertTrue(sql.contains("i.end_time <= ?"), sql);
        // 结束时间和发起时间是两段独立条件，这里不该冒出 start_time 的过滤
        assertFalse(sql.contains("i.start_time >="), sql);
    }

    private String sqlOf(InstanceListQuery query) {
        return boundSql(query).getSql().replaceAll("\\s+", " ");
    }

    private BoundSql boundSql(InstanceListQuery query) {
        MappedStatement statement = configuration.getMappedStatement(STATEMENT);
        return statement.getBoundSql(Map.of("q", query));
    }
}
