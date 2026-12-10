package com.tflow.app.bpm.server.service.impl;

import com.tflow.app.bpm.server.dto.ArchiveRunRequest;
import com.tflow.app.bpm.server.dto.ArchiveRunResponse;
import com.tflow.app.bpm.server.dto.ArchiveStatusResponse;
import com.tflow.app.bpm.server.entity.BizActivity;
import com.tflow.app.bpm.server.entity.BizTask;
import com.tflow.app.bpm.server.entity.BizTaskCandidate;
import com.tflow.app.bpm.server.entity.BizTaskLog;
import com.tflow.app.bpm.server.entity.BpmArchiveJob;
import com.tflow.app.bpm.server.entity.SysFlowInstance;
import com.tflow.app.bpm.server.mapper.normal.BpmArchiveMapper;
import com.tflow.app.bpm.server.mapper.sharding.BpmArchiveShardingMapper;
import com.tflow.app.bpm.server.support.archive.ArchiveTimes;
import com.tflow.web.exception.BizException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 归档逻辑：备份窗口只复制、清理窗口比对后删除，两个阶段都是一批一个事务。
 *
 * <p>状态按阶段推进：备份没跑完就停在「备份未完成」，不再进清理阶段；
 * 备份完成先落一次「备份成功」，再落清理的三个终态。
 *
 * <p>分表之后复制是「查成对象 → 补分片时间 → 按行批量写」，所以断言也从
 * 「INSERT ... SELECT 一条」变成「先 select 再 insertBatch」。
 *
 * <p>时间基准用「昨天」而不是写死日期，避免测试跟着日历过期。
 */
class BpmArchiveServiceImplTest {

    private static final LocalDateTime TODAY_START = LocalDate.now().atStartOfDay();

    private static final LocalDateTime YESTERDAY = TODAY_START.minusDays(1);

    private final BpmArchiveShardingMapper shardingMapper = mock(BpmArchiveShardingMapper.class);
    private final BpmArchiveMapper mapper = mock(BpmArchiveMapper.class);

    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);

    private final HisTableService hisTableService = mock(HisTableService.class);

    private final BpmArchiveServiceImpl service =
            new BpmArchiveServiceImpl(shardingMapper, transactionManager, hisTableService,mapper);

    @Test
    void 备份阶段只复制不删热表() {
        stubTransaction();
        stubArchivedSince(YESTERDAY.minusDays(30));
        when(shardingMapper.countInstancesInWindow(any(), any())).thenReturn(2);
        when(shardingMapper.selectInstanceIdsInWindow(any(), any(), anyInt())).thenReturn(List.of(1L, 2L), List.of());
        when(shardingMapper.selectProcInstIds(List.of(1L, 2L))).thenReturn(List.of("pi-1", "pi-2"));
        stubCopy(List.of(1L, 2L), List.of("pi-1", "pi-2"));

        ArchiveRunResponse response = service.archive(request(YESTERDAY, TODAY_START, 2, 5));

        InOrder order = inOrder(shardingMapper);
        order.verify(shardingMapper).selectInstancesByIds(List.of(1L, 2L));
        order.verify(shardingMapper).insertInstanceHisBatch(anyList());
        order.verify(shardingMapper).insertTaskHisBatch(anyList());
        order.verify(shardingMapper).insertCandidateHisBatch(anyList());
        order.verify(shardingMapper).insertActivityHisBatch(anyList());
        order.verify(shardingMapper).insertTaskLogHisBatch(anyList());

        assertEquals(2, response.getInstanceCount());
        assertEquals(2, response.getArchiveTotal());
        assertEquals(0, response.getArchivePending(), "备份完了就没有未备份的");
        assertEquals(0, response.getDeletedCount(), "清理窗口里没有数据，热表一条都不该删");
        verify(shardingMapper, never()).deleteInstancesByIds(anyList());
        verify(shardingMapper, never()).deleteTasksByIds(anyList());
        assertEquals(BpmArchiveJob.STATUS_PURGE_OK, response.getStatus());
        assertEquals("清理成功", response.getStatusText());
        assertFalse(response.isRerunnable());
    }

    @Test
    void 删除窗口两边一致时按历史表id删热表() {
        stubTransaction();
        stubArchivedSince(YESTERDAY.minusDays(30));
        when(shardingMapper.selectInstanceIdsInWindow(any(), any(), anyInt())).thenReturn(List.of());
        // 历史表 3 条、热表 2 条：多出来那条是上一次已经删过的，不算异常
        when(shardingMapper.selectHisInstanceIdsInWindow(any(), any())).thenReturn(List.of(1L, 2L, 3L));
        when(shardingMapper.selectRuInstanceIdsInWindow(any(), any())).thenReturn(List.of(1L, 2L));
        when(shardingMapper.selectProcInstIds(List.of(1L, 2L))).thenReturn(List.of("pi-1", "pi-2"));
        when(shardingMapper.selectTaskIdsByProcInstIds(List.of("pi-1", "pi-2"))).thenReturn(List.of(101L, 102L));
        when(shardingMapper.deleteInstancesByIds(List.of(1L, 2L))).thenReturn(2);

        ArchiveRunResponse response = service.archive(request(YESTERDAY, TODAY_START, 500, 5));

        InOrder order = inOrder(shardingMapper);
        order.verify(shardingMapper).deleteCandidatesByTaskIds(List.of(101L, 102L));
        order.verify(shardingMapper).deleteTaskLogsByProcInstIds(List.of("pi-1", "pi-2"));
        order.verify(shardingMapper).deleteActivitiesByProcInstIds(List.of("pi-1", "pi-2"));
        order.verify(shardingMapper).deleteTasksByIds(List.of(101L, 102L));
        order.verify(shardingMapper).deleteInstancesByIds(List.of(1L, 2L));

        assertEquals(2, response.getDeletedCount());
        assertEquals(2, response.getPurgeTotal());
        assertEquals(0, response.getPurgePending());
        assertEquals(BpmArchiveJob.STATUS_PURGE_OK, response.getStatus());
    }

    @Test
    void 热表有历史表没有时一条都不删并写错误信息() {
        stubTransaction();
        stubArchivedSince(YESTERDAY.minusDays(30));
        when(shardingMapper.selectInstanceIdsInWindow(any(), any(), anyInt())).thenReturn(List.of());
        when(shardingMapper.selectHisInstanceIdsInWindow(any(), any())).thenReturn(List.of(1L));
        when(shardingMapper.selectRuInstanceIdsInWindow(any(), any())).thenReturn(List.of(1L, 9L));

        ArchiveRunResponse response = service.archive(request(YESTERDAY, TODAY_START, 500, 5));

        verify(shardingMapper, never()).deleteInstancesByIds(anyList());
        verify(shardingMapper, never()).deleteTasksByIds(anyList());
        assertEquals(BpmArchiveJob.STATUS_PURGE_FAILED, response.getStatus());
        assertEquals("清理失败", response.getStatusText());
        // 备份是成功的，只是清理卡住 —— 两边的计数要能分别看出来
        assertEquals(0, response.getArchivePending());
        assertEquals(2, response.getPurgeTotal());
        assertEquals(2, response.getPurgePending(), "一条都没删，两条都还没删");
        assertTrue(response.isRerunnable());
        assertTrue(response.getErrorMsg().contains("对不上"), response.getErrorMsg());
        assertTrue(response.getErrorMsg().contains("9"), response.getErrorMsg());
    }

    @Test
    void 首次运行不清理一周前的数据() {
        stubTransaction();
        when(mapper.selectArchiveFloor()).thenReturn(null);
        when(mapper.selectDeleteWatermark()).thenReturn(null);
        when(shardingMapper.selectInstanceIdsInWindow(any(), any(), anyInt())).thenReturn(List.of());

        ArchiveRunResponse response = service.archive(request(YESTERDAY, TODAY_START, 500, 5));

        // 一周前那一段从来没备份过，删了就没副本，这一段直接跳过
        verify(shardingMapper, never()).selectHisInstanceIdsInWindow(any(), any());
        verify(shardingMapper, never()).selectRuInstanceIdsInWindow(any(), any());
        assertEquals(0, response.getDeletedCount());
        assertEquals(0, response.getPurgeTotal());
    }

    @Test
    void 撞到批数上限时停在备份未完成且不进清理() {
        stubTransaction();
        when(shardingMapper.countInstancesInWindow(any(), any())).thenReturn(5);
        when(shardingMapper.selectInstanceIdsInWindow(any(), any(), anyInt())).thenReturn(List.of(9L));
        stubCopy(List.of(9L), List.of("pi-9"));

        ArchiveRunResponse response = service.archive(request(YESTERDAY, TODAY_START, 1, 1));

        assertEquals(1, response.getInstanceCount());
        assertEquals(5, response.getArchiveTotal());
        assertEquals(4, response.getArchivePending(), "还有 4 个没搬");
        assertEquals(BpmArchiveJob.STATUS_ARCHIVE_INCOMPLETE, response.getStatus());
        assertEquals("备份未完成", response.getStatusText());
        assertTrue(response.isRerunnable());
        // 备份都没搬完，就不该去动热表
        verify(shardingMapper, never()).selectRuInstanceIdsInWindow(any(), any());
        verify(shardingMapper, never()).deleteInstancesByIds(anyList());
    }

    @Test
    void 备份中途失败时只记备份失败() {
        stubTransaction();
        when(shardingMapper.countInstancesInWindow(any(), any())).thenReturn(3);
        when(shardingMapper.selectInstanceIdsInWindow(any(), any(), anyInt()))
                .thenThrow(new IllegalStateException("表锁超时"));

        ArchiveRunResponse response = service.archive(request(YESTERDAY, TODAY_START, null, null));

        assertEquals(BpmArchiveJob.STATUS_ARCHIVE_FAILED, response.getStatus());
        assertEquals("备份失败", response.getStatusText());
        assertEquals(3, response.getArchivePending());
        assertTrue(response.getErrorMsg().contains("表锁超时"), response.getErrorMsg());
        verify(shardingMapper, never()).selectRuInstanceIdsInWindow(any(), any());
    }

    @Test
    void 不传时间时备份昨天并且清理窗口早一周() {
        stubTransaction();
        when(mapper.selectArchiveWatermark()).thenReturn(null);
        // 备份已经跑了很久，起点早于清理窗口
        stubArchivedSince(YESTERDAY.minusDays(8));
        when(shardingMapper.selectInstanceIdsInWindow(any(), any(), anyInt())).thenReturn(List.of());

        service.archive(new ArchiveRunRequest());

        BpmArchiveJob job = capturedJob();
        assertEquals(YESTERDAY, ArchiveTimes.toLocalDateTime(job.getWindowStart()));
        assertEquals(TODAY_START, ArchiveTimes.toLocalDateTime(job.getWindowEnd()));
        // 删的是「一周前那一天」：备份 [11-29, 11-30) → 清理 [11-22, 11-23)
        assertEquals(TODAY_START.minusDays(8), ArchiveTimes.toLocalDateTime(job.getDeleteStart()));
        assertEquals(TODAY_START.minusDays(7), ArchiveTimes.toLocalDateTime(job.getDeleteEnd()));
    }

    @Test
    void 已经追平到最新时窗口为空且不查数据() {
        stubTransaction();
        when(mapper.selectArchiveWatermark()).thenReturn(ArchiveTimes.toDate(TODAY_START));

        ArchiveRunResponse response = service.archive(null);

        assertEquals(0, response.getInstanceCount());
        assertEquals(0, response.getDeletedCount());
        assertEquals(BpmArchiveJob.STATUS_PURGE_OK, response.getStatus());
        verify(shardingMapper, never()).selectInstanceIdsInWindow(any(), any(), anyInt());
        verify(shardingMapper, never()).insertInstanceHisBatch(anyList());
    }

    @Test
    void 重跑沿用原任务的两个窗口() {
        LocalDateTime archiveMark = TODAY_START.minusDays(1);
        LocalDateTime deleteMark = TODAY_START.minusDays(8);
        when(mapper.selectJobById(7L)).thenReturn(job(7L, archiveMark, deleteMark, BpmArchiveJob.STATUS_ARCHIVE_INCOMPLETE));
        stubTransaction();
        when(shardingMapper.selectInstanceIdsInWindow(any(), any(), anyInt())).thenReturn(List.of());

        service.rerun(7L);

        BpmArchiveJob created = capturedJob();
        assertEquals(archiveMark, ArchiveTimes.toLocalDateTime(created.getWindowStart()));
        assertEquals(archiveMark.plusDays(1), ArchiveTimes.toLocalDateTime(created.getWindowEnd()));
        assertEquals(deleteMark, ArchiveTimes.toLocalDateTime(created.getDeleteStart()));
        assertEquals(deleteMark.plusDays(1), ArchiveTimes.toLocalDateTime(created.getDeleteEnd()));
        // 显式给了清理窗口，就不该再按今天的位点 / 起点去改写
        verify(mapper, never()).selectArchiveFloor();
    }

    @Test
    void 已清理成功的任务不允许重跑() {
        when(mapper.selectJobById(8L)).thenReturn(
                job(8L, YESTERDAY, TODAY_START.minusDays(8), BpmArchiveJob.STATUS_PURGE_OK));

        BizException e = assertThrows(BizException.class, () -> service.rerun(8L));

        assertTrue(e.getMessage().contains("不需要重跑"), e.getMessage());
    }

    @Test
    void 重跑不存在的任务报错() {
        when(mapper.selectJobById(404L)).thenReturn(null);

        assertThrows(BizException.class, () -> service.rerun(404L));
    }

    @Test
    void 状态接口给出两个位点与下一次的两个窗口() {
        // 上一次跑完：备份 [11-28, 11-29)、清理 [11-21, 11-22)
        LocalDateTime archiveMark = TODAY_START.minusDays(1);
        LocalDateTime deleteMark = TODAY_START.minusDays(8);
        when(mapper.selectArchiveWatermark()).thenReturn(ArchiveTimes.toDate(archiveMark));
        when(mapper.selectDeleteWatermark()).thenReturn(ArchiveTimes.toDate(deleteMark));
        stubArchivedSince(archiveMark.minusDays(30));

        BpmArchiveJob last = job(7L, archiveMark.minusDays(1), deleteMark.minusDays(1),
                BpmArchiveJob.STATUS_PURGE_OK);
        last.setInstanceCount(12);
        last.setDeletedCount(10);
        when(mapper.selectRecentJobs(1)).thenReturn(List.of(last));

        ArchiveStatusResponse status = service.status();

        assertEquals(ArchiveTimes.toDate(archiveMark), status.getArchiveWatermark());
        assertEquals(ArchiveTimes.toDate(deleteMark), status.getQueryBefore());
        // 下一次备份接着位点往后一天
        assertEquals(ArchiveTimes.toDate(archiveMark), status.getNextWindowStart());
        assertEquals(ArchiveTimes.toDate(archiveMark.plusDays(1)), status.getNextWindowEnd());
        // 下一次清理比它早一周
        assertEquals(ArchiveTimes.toDate(deleteMark), status.getNextDeleteStart());
        assertEquals(ArchiveTimes.toDate(deleteMark.plusDays(1)), status.getNextDeleteEnd());
        assertEquals(12, status.getLastJob().getInstanceCount());
    }

    @Test
    void 从未归档过时位点为空() {
        when(mapper.selectArchiveWatermark()).thenReturn(null);
        when(mapper.selectDeleteWatermark()).thenReturn(null);
        when(mapper.selectRecentJobs(1)).thenReturn(List.of());

        ArchiveStatusResponse status = service.status();

        assertNull(status.getArchiveWatermark());
        assertNull(status.getQueryBefore());
        assertNull(status.getLastJob());
        assertEquals(ArchiveTimes.toDate(YESTERDAY), status.getNextWindowStart());
        assertEquals(ArchiveTimes.toDate(TODAY_START), status.getNextWindowEnd());
    }

    @Test
    void 不允许归档今天的数据() {
        ArchiveRunRequest request = new ArchiveRunRequest();
        request.setWindowStart(ArchiveTimes.toDate(TODAY_START));

        assertThrows(BizException.class, () -> service.archive(request));
    }

    @Test
    void 只给备份窗口时清理窗口仍按保留天数推算() {
        stubTransaction();
        stubArchivedSince(YESTERDAY.minusDays(30));
        when(shardingMapper.selectInstanceIdsInWindow(any(), any(), anyInt())).thenReturn(List.of());

        // 用户只挑了备份时间：清理窗口照旧按保留天数往后退一周
        ArchiveRunResponse response = service.archive(request(YESTERDAY, TODAY_START, 500, 5));

        BpmArchiveJob job = capturedJob();
        assertEquals(YESTERDAY, ArchiveTimes.toLocalDateTime(job.getWindowStart()));
        assertEquals(TODAY_START.minusDays(8), ArchiveTimes.toLocalDateTime(job.getDeleteStart()));
        assertEquals(TODAY_START.minusDays(7), ArchiveTimes.toLocalDateTime(job.getDeleteEnd()));
        assertEquals(BpmArchiveJob.STATUS_PURGE_OK, response.getStatus());
    }

    @Test
    void 只给清理窗口时备份窗口仍按位点推算() {
        stubTransaction();
        when(mapper.selectArchiveWatermark()).thenReturn(ArchiveTimes.toDate(YESTERDAY.minusDays(2)));
        stubArchivedSince(YESTERDAY.minusDays(30));
        when(shardingMapper.selectInstanceIdsInWindow(any(), any(), anyInt())).thenReturn(List.of());
        when(shardingMapper.selectHisInstanceIdsInWindow(any(), any())).thenReturn(List.of());
        when(shardingMapper.selectRuInstanceIdsInWindow(any(), any())).thenReturn(List.of());

        ArchiveRunRequest request = new ArchiveRunRequest();
        request.setDeleteStart(ArchiveTimes.toDate(TODAY_START.minusDays(5)));
        request.setDeleteEnd(ArchiveTimes.toDate(TODAY_START.minusDays(4)));
        service.archive(request);

        BpmArchiveJob job = capturedJob();
        // 备份接着位点走
        assertEquals(YESTERDAY.minusDays(2), ArchiveTimes.toLocalDateTime(job.getWindowStart()));
        assertEquals(YESTERDAY.minusDays(1), ArchiveTimes.toLocalDateTime(job.getWindowEnd()));
        // 清理用用户挑的那一段，不被保留天数 / 位点改写
        assertEquals(TODAY_START.minusDays(5), ArchiveTimes.toLocalDateTime(job.getDeleteStart()));
        assertEquals(TODAY_START.minusDays(4), ArchiveTimes.toLocalDateTime(job.getDeleteEnd()));
    }

    @Test
    void 清理窗口只传一头时报错() {
        ArchiveRunRequest request = new ArchiveRunRequest();
        request.setDeleteStart(ArchiveTimes.toDate(TODAY_START.minusDays(5)));

        BizException e = assertThrows(BizException.class, () -> service.archive(request));

        assertTrue(e.getMessage().contains("成对"), e.getMessage());
        // 校验在开跑之前，不该留下任何流水
        verify(mapper, never()).insertJob(any());
    }

    @Test
    void 流程结束时把这一个实例整段复制进历史表() {
        stubTransaction();
        when(shardingMapper.selectInstanceIdByFlowableId("pi-1")).thenReturn(42L);
        when(shardingMapper.selectFinishedInstanceId(42L)).thenReturn(42L);
        stubCopy(List.of(42L), List.of("pi-1"));

        boolean copied = service.archiveFinishedInstance("pi-1");

        assertTrue(copied);
        InOrder order = inOrder(shardingMapper);
        order.verify(shardingMapper).insertInstanceHisBatch(anyList());
        order.verify(shardingMapper).insertTaskHisBatch(anyList());
        order.verify(shardingMapper).insertCandidateHisBatch(anyList());
        order.verify(shardingMapper).insertActivityHisBatch(anyList());
        order.verify(shardingMapper).insertTaskLogHisBatch(anyList());
        // 只是复制，不碰热表
        verify(shardingMapper, never()).deleteInstancesByIds(anyList());
    }

    @Test
    void 复制时把实例完成时间补给子表() {
        stubTransaction();
        when(shardingMapper.selectInstanceIdByFlowableId("pi-1")).thenReturn(42L);
        when(shardingMapper.selectFinishedInstanceId(42L)).thenReturn(42L);
        stubCopy(List.of(42L), List.of("pi-1"));

        service.archiveFinishedInstance("pi-1");

        // 子表的分片键必须等于所属实例的 end_time，否则会写进别的季度表
        Date instanceEndTime = ArchiveTimes.toDate(YESTERDAY);
        ArgumentCaptor<List<BizTask>> tasks = ArgumentCaptor.forClass(List.class);
        verify(shardingMapper).insertTaskHisBatch(tasks.capture());
        assertEquals(instanceEndTime, tasks.getValue().get(0).getInstanceCompleteTime());
    }

    @Test
    void 归档前先确保目标季度的分表存在() {
        stubTransaction();
        stubArchivedSince(YESTERDAY.minusDays(30));
        when(shardingMapper.selectInstanceIdsInWindow(any(), any(), anyInt())).thenReturn(List.of());
        when(shardingMapper.selectHisInstanceIdsInWindow(any(), any())).thenReturn(List.of());
        when(shardingMapper.selectRuInstanceIdsInWindow(any(), any())).thenReturn(List.of());

        service.archive(request(YESTERDAY, TODAY_START, 500, 5));

        // 窗口两端各确认一次；create table 会隐式提交，所以必须在事务外先备好
        verify(hisTableService).ensureQuarter(ArchiveTimes.toDate(YESTERDAY));
        verify(hisTableService).ensureQuarter(ArchiveTimes.toDate(TODAY_START));
    }

    @Test
    void 镜像还没落成结束态时不复制历史表() {
        when(shardingMapper.selectInstanceIdByFlowableId("pi-2")).thenReturn(7L);
        // 结束事件是在事务提交前派发的，这时 status 还是「进行中」
        when(shardingMapper.selectFinishedInstanceId(7L)).thenReturn(null);

        assertFalse(service.archiveFinishedInstance("pi-2"));

        // 一旦把「进行中」的版本复制进去，历史表的主键去重会让真正的结束态再也盖不上
        verify(shardingMapper, never()).insertInstanceHisBatch(anyList());
    }

    @Test
    void 热表里没有这个实例时静默跳过() {
        when(shardingMapper.selectInstanceIdByFlowableId("pi-3")).thenReturn(null);

        assertFalse(service.archiveFinishedInstance("pi-3"));

        verify(shardingMapper, never()).insertInstanceHisBatch(anyList());
    }

    @Test
    void 重复触发时实例已经在历史表里按未复制返回() {
        stubTransaction();
        when(shardingMapper.selectInstanceIdByFlowableId("pi-4")).thenReturn(8L);
        when(shardingMapper.selectFinishedInstanceId(8L)).thenReturn(8L);
        stubCopy(List.of(8L), List.of("pi-4"));
        // INSERT IGNORE 命中重复行，插入 0 条
        when(shardingMapper.insertInstanceHisBatch(anyList())).thenReturn(0);

        assertFalse(service.archiveFinishedInstance("pi-4"));
    }

    @Test
    void 实例id为空时什么都不做() {
        assertFalse(service.archiveFinishedInstance(null));
        assertFalse(service.archiveFinishedInstance(" "));

        verify(shardingMapper, never()).selectInstanceIdByFlowableId(any());
    }

    // ==================== 夹具 ====================

    /**
     * 让「查出来再批量写」这条路走通：一条实例 + 一条任务 + 一条候选 / 轨迹 / 日志。
     *
     * <p>实例的 {@code end_time} 统一用「昨天」，配合 {@link #复制时把实例完成时间补给子表}
     * 断言分片键填对了。
     */
    private void stubCopy(List<Long> instanceIds, List<String> procInstIds) {
        Date endTime = ArchiveTimes.toDate(YESTERDAY);
        List<SysFlowInstance> instances = new ArrayList<>();
        for (int i = 0; i < instanceIds.size(); i++) {
            SysFlowInstance row = new SysFlowInstance();
            row.setId(instanceIds.get(i));
            row.setFlowableInstanceId(procInstIds.get(i));
            row.setEndTime(endTime);
            instances.add(row);
        }
        when(shardingMapper.selectInstancesByIds(instanceIds)).thenReturn(instances);

        List<BizTask> tasks = new ArrayList<>();
        for (int i = 0; i < procInstIds.size(); i++) {
            BizTask task = new BizTask();
            task.setId(101L + i);
            task.setFlowProcInstId(procInstIds.get(i));
            tasks.add(task);
        }
        List<Long> taskIds = tasks.stream().map(BizTask::getId).toList();
        when(shardingMapper.selectTasksByProcInstIds(procInstIds)).thenReturn(tasks);

        BizTaskCandidate candidate = new BizTaskCandidate();
        candidate.setId(201L);
        candidate.setBizTaskId(taskIds.get(0));
        when(shardingMapper.selectCandidatesByTaskIds(taskIds)).thenReturn(List.of(candidate));

        BizActivity activity = new BizActivity();
        activity.setId(301L);
        activity.setFlowProcInstId(procInstIds.get(0));
        when(shardingMapper.selectActivitiesByProcInstIds(procInstIds)).thenReturn(List.of(activity));

        BizTaskLog taskLog = new BizTaskLog();
        taskLog.setId(401L);
        taskLog.setFlowProcInstId(procInstIds.get(0));
        when(shardingMapper.selectTaskLogsByProcInstIds(procInstIds)).thenReturn(List.of(taskLog));

        when(shardingMapper.insertInstanceHisBatch(anyList())).thenReturn(instanceIds.size());
    }

    /**
     * 假装归档已经跑了很久（起点远早于清理窗口），这样清理阶段才会真的执行
     */
    private void stubArchivedSince(LocalDateTime floor) {
        when(mapper.selectArchiveFloor()).thenReturn(ArchiveTimes.toDate(floor));
    }

    private void stubTransaction() {
        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
    }

    private BpmArchiveJob capturedJob() {
        ArgumentCaptor<BpmArchiveJob> captor = ArgumentCaptor.forClass(BpmArchiveJob.class);
        verify(mapper).insertJob(captor.capture());
        return captor.getValue();
    }

    private static BpmArchiveJob job(Long id, LocalDateTime archiveStart, LocalDateTime deleteStart, int status) {
        BpmArchiveJob job = new BpmArchiveJob();
        job.setId(id);
        job.setWindowStart(ArchiveTimes.toDate(archiveStart));
        job.setWindowEnd(ArchiveTimes.toDate(archiveStart.plusDays(1)));
        job.setDeleteStart(ArchiveTimes.toDate(deleteStart));
        job.setDeleteEnd(ArchiveTimes.toDate(deleteStart.plusDays(1)));
        job.setInstanceCount(0);
        job.setDeletedCount(0);
        job.setArchiveTotal(0);
        job.setArchivePending(0);
        job.setPurgeTotal(0);
        job.setPurgePending(0);
        job.setStatus(status);
        return job;
    }

    private static ArchiveRunRequest request(LocalDateTime start, LocalDateTime end,
                                             Integer batchSize, Integer maxBatches) {
        ArchiveRunRequest request = new ArchiveRunRequest();
        request.setWindowStart(ArchiveTimes.toDate(start));
        request.setWindowEnd(ArchiveTimes.toDate(end));
        request.setBatchSize(batchSize);
        request.setMaxBatches(maxBatches);
        return request;
    }
}
