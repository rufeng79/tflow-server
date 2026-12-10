package com.tflow.app.bpm.server.service.impl;

import com.tflow.app.bpm.server.dto.InstanceListQuery;
import com.tflow.app.bpm.server.support.archive.ArchiveTimes;
import com.tflow.web.exception.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 流程查询的状态规则：必选、多选、进行中与其它互斥、按状态选表、结束时间窗口。
 *
 * <p>这几条都是纯函数（{@code RuntimeServiceImpl} 里的 static），
 * 不需要把整个 Service 的依赖都 mock 出来。
 */
class RuntimeQueryRulesTest {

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
}
