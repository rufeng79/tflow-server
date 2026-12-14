package com.tflow.app.bpm.server.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.tflow.app.bpm.server.dto.InstanceListQuery;
import com.tflow.app.bpm.server.entity.FlowDefinition;
import com.tflow.app.bpm.server.entity.SysFlowInstance;
import com.tflow.app.bpm.server.mapper.normal.FlowDefinitionMapper;
import com.tflow.app.bpm.server.service.impl.RuntimeServiceImpl.TaskListFilter;
import com.tflow.app.bpm.server.support.archive.ArchiveTimes;
import com.tflow.web.exception.BizException;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 流程查询的状态规则：必选、多选、进行中与其它互斥、按状态选表、结束时间窗口。
 *
 * <p>这几条都是纯函数（{@code RuntimeServiceImpl} 里的 static），
 * 不需要把整个 Service 的依赖都 mock 出来。
 */
class RuntimeQueryRulesTest {

    @BeforeAll
    static void initLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, FlowDefinition.class);
        TableInfoHelper.initTableInfo(assistant, SysFlowInstance.class);
    }

    // ==================== 状态：必选 / 多选 / 互斥 ====================

    @Test
    @DisplayName("状态必选：不传 / 空 / 全空串都报错")
    void statusIsRequired() {
        assertThrows(BizException.class, () -> RuntimeServiceImpl.normalizeStatuses(null));
        assertThrows(BizException.class, () -> RuntimeServiceImpl.normalizeStatuses(List.of()));
        assertThrows(BizException.class, () -> RuntimeServiceImpl.normalizeStatuses(Arrays.asList("", " ")));
    }

    @Test
    @DisplayName("多选：逗号串也能拆开，重复值去重")
    void normalizesCommaSeparatedAndDuplicates() {
        assertAll(
                () -> assertTrue(RuntimeServiceImpl.normalizeStatuses(List.of("running")).contains("running")),
                () -> assertTrue(RuntimeServiceImpl
                        .normalizeStatuses(List.of("completed,rejected"))
                        .containsAll(List.of("completed", "rejected"))),
                () -> assertTrue(RuntimeServiceImpl
                        .normalizeStatuses(List.of("completed", "completed"))
                        .size() == 1),
                () -> assertTrue(RuntimeServiceImpl.normalizeStatuses(List.of(" COMPLETED ")).contains("completed"))
        );
    }

    @Test
    @DisplayName("进行中不能和其它状态一起查")
    void runningIsExclusive() {
        BizException e = assertThrows(BizException.class,
                () -> RuntimeServiceImpl.normalizeStatuses(List.of("running", "completed")));
        assertTrue(e.getMessage().contains("进行中"), e.getMessage());
    }

    @Test
    @DisplayName("不认识的状态直接报错，不静默忽略")
    void rejectsUnknownStatus() {
        assertThrows(BizException.class, () -> RuntimeServiceImpl.normalizeStatuses(List.of("finished")));
    }

    // ==================== 选表 ====================

    @Test
    @DisplayName("进行中查热表，其它状态查历史表")
    void routesTableByStatus() {
        assertAll(
                () -> assertFalse(RuntimeServiceImpl.resolveHistoryQuery(null, List.of("running"))),
                () -> assertTrue(RuntimeServiceImpl.resolveHistoryQuery(null, List.of("completed"))),
                () -> assertTrue(RuntimeServiceImpl.resolveHistoryQuery(null, List.of("completed", "rejected"))),
                () -> assertTrue(RuntimeServiceImpl.resolveHistoryQuery(null, List.of("cancelled")))
        );
    }

    @Test
    @DisplayName("source 显式给了就听它的（运维排查用）")
    void explicitSourceWins() {
        assertTrue(RuntimeServiceImpl.resolveHistoryQuery("his", List.of("running")));
        assertFalse(RuntimeServiceImpl.resolveHistoryQuery("hot", List.of("completed")));
    }

    @Test
    @DisplayName("三个状态各亮自己的开关")
    void appliesStatusFlags() {
        InstanceListQuery query = new InstanceListQuery();
        RuntimeServiceImpl.applyStatusFilter(query, List.of("completed", "rejected", "cancelled"));

        assertTrue(query.isStatusFiltered());
        assertTrue(query.isIncludeCompleted());
        assertTrue(query.isIncludeRejected());
        assertTrue(query.isIncludeCancelled());
        assertFalse(query.isIncludeRunning());
    }

    // ==================== 结束时间 ====================

    @Test
    @DisplayName("查已结束的流程必须带结束时间")
    void endTimeIsRequiredForFinishedStatuses() {
        BizException e = assertThrows(BizException.class,
                () -> RuntimeServiceImpl.validateEndTimeWindow(null, null));
        assertTrue(e.getMessage().contains("结束时间"), e.getMessage());
    }

    @Test
    @DisplayName("结束时间最多往回查两个月")
    void endTimeIsLimitedToTwoMonths() {
        LocalDateTime tooOld = LocalDate.now().minusMonths(2).minusDays(1).atStartOfDay();
        BizException e = assertThrows(BizException.class, () -> RuntimeServiceImpl.validateEndTimeWindow(
                ArchiveTimes.toDate(tooOld), ArchiveTimes.toDate(tooOld.plusDays(1))));
        assertTrue(e.getMessage().contains("2 个月"), e.getMessage());

        // 两个月内可以查
        LocalDateTime ok = LocalDate.now().minusMonths(1).atStartOfDay();
        RuntimeServiceImpl.validateEndTimeWindow(
                ArchiveTimes.toDate(ok), ArchiveTimes.toDate(ok.plusDays(1)));
    }

    @Test
    @DisplayName("结束时间的开始不能晚于结束")
    void endTimeRangeMustBeOrdered() {
        LocalDateTime now = LocalDate.now().atStartOfDay();
        assertThrows(BizException.class, () -> RuntimeServiceImpl.validateEndTimeWindow(
                ArchiveTimes.toDate(now), ArchiveTimes.toDate(now.minusDays(1))));
    }

    // ==================== 任务列表筛选 ====================

    @Test
    @DisplayName("任务列表筛选条件都为空时不加过滤")
    void taskListFilterIsNullWhenBlank() {
        assertNull(RuntimeServiceImpl.resolveTaskListFilter(null, null, null));
        assertNull(RuntimeServiceImpl.resolveTaskListFilter(null, " ", "  "));
    }

    @Test
    @DisplayName("只传 keyword 时保留去空格后的值，category 不限")
    void taskListFilterWithOnlyKeyword() {
        FlowDefinitionMapper mapper = mock(FlowDefinitionMapper.class);
        when(mapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        TaskListFilter filter = RuntimeServiceImpl.resolveTaskListFilter(mapper, null, "  张三  ");

        assertNotNull(filter);
        assertNull(filter.categoryDefinitionIds());
        assertEquals("张三", filter.keyword());
        assertFalse(filter.excludesAllDefinitions());
    }

    @Test
    @DisplayName("category 精确解析、keyword 流程名解析为各自独立的 definition id 集合")
    void taskListFilterResolvesDefinitionIds() {
        FlowDefinitionMapper mapper = mock(FlowDefinitionMapper.class);
        FlowDefinition first = new FlowDefinition();
        first.setId(1L);
        FlowDefinition second = new FlowDefinition();
        second.setId(2L);
        FlowDefinition withoutId = new FlowDefinition();
        // 两次查询：category 命中的定义、keyword 流程名命中的定义
        when(mapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(first, second, withoutId), List.of(second));

        TaskListFilter filter = RuntimeServiceImpl.resolveTaskListFilter(mapper, " leave ", " 请假 ");

        assertNotNull(filter);
        assertEquals(Set.of(1L, 2L), filter.categoryDefinitionIds());
        assertEquals("请假", filter.keyword());
        assertEquals(Set.of(2L), filter.keywordDefinitionIds());
        assertFalse(filter.excludesAllDefinitions());
    }

    @Test
    @DisplayName("category 没匹配到任何流程时短路为空页（keyword 的流程名命中不影响 category 硬条件）")
    void taskListFilterDetectsNoMatchingCategory() {
        FlowDefinitionMapper mapper = mock(FlowDefinitionMapper.class);
        // 第一次 category 查询空，第二次 keyword 流程名查询命中一条
        FlowDefinition nameHit = new FlowDefinition();
        nameHit.setId(9L);
        when(mapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(), List.of(nameHit));

        TaskListFilter filter = RuntimeServiceImpl.resolveTaskListFilter(mapper, "unknown", "请假");

        assertNotNull(filter);
        assertTrue(filter.excludesAllDefinitions());
        assertEquals(Set.of(9L), filter.keywordDefinitionIds());
    }

    @Test
    @DisplayName("keyword 的流程名与发起人按 OR 组合，且被括号包住不与 category 的 AND 混在一起")
    void taskFilterGroupsKeywordOrSeparatelyFromCategoryAnd() {
        TaskListFilter filter = new TaskListFilter(Set.of(1L, 2L), "请假", Set.of(3L));
        LambdaQueryWrapper<SysFlowInstance> w = new LambdaQueryWrapper<>();

        RuntimeServiceImpl.applyTaskFilter(w, filter);

        String sql = w.getSqlSegment();
        // category 的 IN 在括号外，keyword 的 IN + LIKE 在同一个括号里用 OR 相连
        assertTrue(sql.matches("(?s).*flow_definition_id\\s+IN\\s*\\(.*\\).*AND\\s*\\(.*flow_definition_id\\s+IN.*OR.*start_by_name\\s+LIKE.*\\).*"),
                sql);
    }

    @Test
    @DisplayName("keyword 流程名没命中时只有发起人姓名一支，不留前导 OR")
    void taskFilterKeywordWithoutNameMatchKeepsOnlyStarterLike() {
        TaskListFilter filter = new TaskListFilter(null, "张三", Set.of());
        LambdaQueryWrapper<SysFlowInstance> w = new LambdaQueryWrapper<>();

        RuntimeServiceImpl.applyTaskFilter(w, filter);

        String sql = w.getSqlSegment();
        assertTrue(sql.contains("start_by_name"), sql);
        assertTrue(sql.contains("LIKE"), sql);
        assertFalse(sql.contains("OR"), sql);
        assertFalse(sql.trim().startsWith("AND"), sql);
    }
}
