package com.tflow.app.bpm.server.service.impl;

import com.tflow.app.bpm.server.dto.ArchiveJobQuery;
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
import com.tflow.app.bpm.server.service.BpmArchiveService;
import com.tflow.app.bpm.server.support.archive.ArchiveMismatchException;
import com.tflow.app.bpm.server.support.archive.ArchiveTimes;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.web.exception.BizException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 归档实现 —— 先备份、后清理，两个阶段各用一个时间窗，一批一个事务。
 *
 * <p><b>阶段 1 备份：</b>{@code end_time ∈ [windowStart, windowEnd)} 的已结束实例，
 * 连同任务 / 候选池 / 轨迹 / 日志复制进 {@code *_his}。<b>这一步不删热表</b>，
 * 复制是 {@code INSERT IGNORE}，失败重跑同一窗口不会重复。
 *
 * <p><b>阶段 2 清理：</b>删除窗口 = 备份窗口整体往前推 {@code retentionDays} 天。
 * 先按窗口取历史表的 id、再按同样的窗口取热表的 id：
 * <ul>
 *   <li>热表里有、历史表里没有 —— 说明存在「没备份就想删」的数据，整个窗口一条不删，
 *       差异写进 {@code bpm_archive_job.error_msg}，位点不推进；</li>
 *   <li>两边能对上（历史表还多出来的那部分只是上次已经删过），按历史表的 id 删热表，
 *       子表倒着删：候选池 → 日志 → 轨迹 → 任务 → 实例。</li>
 * </ul>
 *
 * <p><b>为什么要分两个窗口：</b>备份和清理错开一周，热表里始终留着最近一周的数据，
 * 列表 / 待办 / 详情都还查得到；等一周后历史表里确认有副本了，再从热表清掉。
 *
 * <p><b>状态是分阶段推进的：</b>备份没跑完（撞批数上限）就直接收尾成「备份未完成」，
 * 不进清理阶段 —— 否则这一行既说不清备份状态也说不清清理状态。备份完成先落一次
 * 「备份成功」，再进清理，最后落到「清理成功 / 清理未完成 / 清理失败」。
 *
 * <p><b>位点：</b>备份完成的行才推进备份位点，清理成功的行才推进查询切换位点，
 * 所以任何一步失败都会在下次重跑同一窗口，不会留下半截状态。
 *
 * <p><b>还有一条即时路径：</b>流程一结束（{@code FlowFinishArchiveListener}）就把<b>这一个实例</b>
 * 复制进 {@code *_his}，不等日终窗口 —— 「流程查询」按状态选表（进行中查热表、已结束查历史表）
 * 靠的就是它。两条路径共用同一套复制语句，都是 {@code INSERT IGNORE}，重复跑不会重复写。
 */
@Slf4j
@Service
public class BpmArchiveServiceImpl implements BpmArchiveService {

    /**
     * 单批实例数默认值
     */
    private static final int DEFAULT_BATCH_SIZE = 500;

    /**
     * 单次调用默认批数 —— 500 × 20 ≈ 1 万个实例，一次 HTTP 不至于跑成几十分钟
     */
    private static final int DEFAULT_MAX_BATCHES = 20;

    private static final int MAX_BATCH_SIZE = 5_000;

    private static final int MAX_BATCHES_LIMIT = 1_000;

    /**
     * 热表保留天数默认值：删除窗口比备份窗口早一周
     */
    private static final int DEFAULT_RETENTION_DAYS = 7;

    private static final int MAX_RETENTION_DAYS = 365;

    private static final int DEFAULT_PAGE_SIZE = 10;

    private static final int MAX_PAGE_SIZE = 100;

    private static final int ERROR_MSG_MAX_LENGTH = 1_000;

    private final BpmArchiveShardingMapper archiveShardingMapper;
    private final BpmArchiveMapper archiveMapper;

    private final TransactionTemplate transactionTemplate;

    /** 写历史表之前要确保目标季度的分表存在，否则路由到不存在的表直接报错 */
    private final HisTableService hisTableService;

    public BpmArchiveServiceImpl(BpmArchiveShardingMapper archiveShardingMapper,
                                 PlatformTransactionManager transactionManager,
                                 HisTableService hisTableService,BpmArchiveMapper archiveMapper) {
        this.archiveShardingMapper = archiveShardingMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.hisTableService = hisTableService;
        this.archiveMapper = archiveMapper;
    }

    @Override
    public ArchiveRunResponse archive(ArchiveRunRequest request) {
        // 清理窗口是两个时间点，只给一头没法围成区间（备份窗口可以只给一头，按一天补齐）
        if (request != null
                && (request.getDeleteStart() == null) != (request.getDeleteEnd() == null)) {
            throw new BizException("ARCHIVE-400", "bpm.error.cleanup.window.pair.required");
        }

        int batchSize = clamp(request == null ? null : request.getBatchSize(),
                DEFAULT_BATCH_SIZE, 1, MAX_BATCH_SIZE);
        int maxBatches = clamp(request == null ? null : request.getMaxBatches(),
                DEFAULT_MAX_BATCHES, 1, MAX_BATCHES_LIMIT);
        int retentionDays = clamp(request == null ? null : request.getRetentionDays(),
                DEFAULT_RETENTION_DAYS, 1, MAX_RETENTION_DAYS);

        LocalDateTime[] window = resolveArchiveWindow(request);
        LocalDateTime[] deleteWindow = resolveDeleteWindow(window[0], window[1], retentionDays, request);

        Date from = ArchiveTimes.toDate(window[0]);
        Date to = ArchiveTimes.toDate(window[1]);

        BpmArchiveJob job = new BpmArchiveJob();
        job.setWindowStart(from);
        job.setWindowEnd(to);
        job.setDeleteStart(ArchiveTimes.toDate(deleteWindow[0]));
        job.setDeleteEnd(ArchiveTimes.toDate(deleteWindow[1]));
        job.setInstanceCount(0);
        job.setDeletedCount(0);
        // 「需要备份的总数」在开跑前算一次：跑完之后这个数就只能是推断，不如先落库
        job.setArchiveTotal(archiveShardingMapper.countInstancesInWindow(from, to));
        job.setArchivePending(job.getArchiveTotal());
        job.setPurgeTotal(0);
        job.setPurgePending(0);
        job.setStatus(BpmArchiveJob.STATUS_RUNNING);
        job.setStartAt(new Date());
        archiveMapper.insertJob(job);

        runPhases(job, window, deleteWindow, batchSize, maxBatches);
        return toResponse(job);
    }

    /**
     * 流程结束时的即时归档：把一个实例连同任务 / 候选池 / 轨迹 / 日志复制进 {@code *_his}。
     *
     * <p><b>为什么要有这条路径：</b>流程查询按状态选表 —— 进行中读热表、已结束读历史表。
     * 如果只靠日终的窗口任务，「刚结束」的实例要等到第二天才进历史表，那段时间查「已完成」
     * 是查不到的。所以在 {@code PROCESS_COMPLETED} / {@code PROCESS_CANCELLED} 之后补一次复制。
     *
     * <p><b>为什么在事务提交后跑：</b>结束事件是在 Flowable 的命令里派发的，那一刻
     * {@code bpm_ru_flow_instance} 的结束态（status / result / end_time）还没写进去 ——
     * 这时候复制会把「进行中」的版本固化进历史表（{@code INSERT IGNORE} 之后再也盖不上）。
     * 调用方（{@code FlowFinishArchiveListener}）用 afterCommit 保证只在数据落定后触发。
     */
    @Override
    public boolean archiveFinishedInstance(String flowableInstanceId) {
        if (flowableInstanceId == null || flowableInstanceId.isBlank()) {
            return false;
        }
        Long instanceId = archiveShardingMapper.selectInstanceIdByFlowableId(flowableInstanceId);
        if (instanceId == null) {
            // 热表里没有这行：要么早被清理掉了（历史表里已有副本），要么镜像还没落库
            log.debug("流程结束时热表里没有这个实例，跳过即时归档：instance={}", flowableInstanceId);
            return false;
        }
        if (archiveShardingMapper.selectFinishedInstanceId(instanceId) == null) {
            // 兜底：镜像行还不是结束态就先不复制，免得把「进行中」的版本固化进历史表
            log.warn("流程结束但镜像还不是结束态，跳过即时归档（交给日终任务）：instance={}", flowableInstanceId);
            return false;
        }

        // 事务外先把目标季度表备好：CREATE TABLE 会隐式提交，放进事务里不干净
        for (SysFlowInstance row : archiveShardingMapper.selectInstancesByIds(List.of(instanceId))) {
            hisTableService.ensureQuarter(row.getEndTime());
        }

        Boolean copied = transactionTemplate.execute(status -> copyToHistory(List.of(instanceId)) > 0);        if (Boolean.TRUE.equals(copied)) {
            log.info("流程结束，已归档到历史表：instance={}", flowableInstanceId);
            return true;
        }
        // 已经是历史表里的行（重复触发），子表也早已复制过
        log.debug("流程结束时该实例已在历史表里：instance={}", flowableInstanceId);
        return false;
    }

    @Override
    public ArchiveRunResponse rerun(Long jobId) {
        if (jobId == null) {
            throw new BizException("ARCHIVE-400", "bpm.error.job.id.required");
        }
        BpmArchiveJob origin = archiveMapper.selectJobById(jobId);
        if (origin == null) {
            throw new BizException("ARCHIVE-404", "归档任务不存在：" + jobId);
        }
        if (BpmArchiveJob.finished(origin.getStatus())) {
            throw new BizException("ARCHIVE-400", "bpm.error.task.already.cleaned");
        }
        if (origin.getStatus() != null && origin.getStatus() == BpmArchiveJob.STATUS_RUNNING) {
            throw new BizException("ARCHIVE-400", "bpm.error.task.still.running");
        }

        // 原样还原当时的两个窗口：清理窗口不能按今天的保留天数重算，否则会去动另一段时间
        ArchiveRunRequest request = new ArchiveRunRequest();
        request.setWindowStart(origin.getWindowStart());
        request.setWindowEnd(origin.getWindowEnd());
        request.setDeleteStart(origin.getDeleteStart());
        request.setDeleteEnd(origin.getDeleteEnd());
        log.info("重跑归档任务 {}：备份窗口 [{}, {})，清理窗口 [{}, {})", jobId,
                ArchiveTimes.display(ArchiveTimes.toLocalDateTime(origin.getWindowStart())),
                ArchiveTimes.display(ArchiveTimes.toLocalDateTime(origin.getWindowEnd())),
                ArchiveTimes.display(ArchiveTimes.toLocalDateTime(origin.getDeleteStart())),
                ArchiveTimes.display(ArchiveTimes.toLocalDateTime(origin.getDeleteEnd())));
        return archive(request);
    }

    @Override
    public ArchiveStatusResponse status() {
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        LocalDateTime archiveMark = ArchiveTimes.toLocalDateTime(archiveWatermark());

        ArchiveStatusResponse response = new ArchiveStatusResponse();
        response.setArchiveWatermark(ArchiveTimes.toDate(archiveMark));
        response.setQueryBefore(queryBefore());

        // 下一次不带参数调用会归档的窗口：接着位点往后一天；没有位点时默认回补昨天
        LocalDateTime nextStart = archiveMark != null ? archiveMark : todayStart.minusDays(1);
        LocalDateTime nextEnd = nextStart.plusDays(1);
        if (nextEnd.isAfter(todayStart)) {
            nextEnd = todayStart;
        }
        if (!nextEnd.isAfter(nextStart)) {
            nextEnd = nextStart;
        }
        response.setNextWindowStart(ArchiveTimes.toDate(nextStart));
        response.setNextWindowEnd(ArchiveTimes.toDate(nextEnd));

        LocalDateTime[] deleteWindow = resolveDeleteWindow(nextStart, nextEnd, DEFAULT_RETENTION_DAYS, null);
        response.setNextDeleteStart(ArchiveTimes.toDate(deleteWindow[0]));
        response.setNextDeleteEnd(ArchiveTimes.toDate(deleteWindow[1]));

        List<BpmArchiveJob> recent = archiveMapper.selectRecentJobs(1);
        if (recent != null && !recent.isEmpty()) {
            response.setLastJob(toResponse(recent.get(0)));
        }
        return response;
    }

    @Override
    public PageResponse<ArchiveRunResponse> pageJobs(ArchiveJobQuery query) {
        ArchiveJobQuery safe = query == null ? new ArchiveJobQuery() : query;
        int page = Math.max(1, safe.getPage() == null ? 1 : safe.getPage());
        int size = clamp(safe.getSize(), DEFAULT_PAGE_SIZE, 1, MAX_PAGE_SIZE);

        long total = archiveMapper.countJobs(safe.getStatus(), safe.getWindowStartFrom(), safe.getWindowEndTo());
        if (total == 0) {
            return new PageResponse<>(new ArrayList<>(), page, size, 0);
        }
        List<BpmArchiveJob> jobs = archiveMapper.selectJobPage(safe.getStatus(),
                safe.getWindowStartFrom(), safe.getWindowEndTo(), (page - 1) * size, size);
        List<ArchiveRunResponse> list = new ArrayList<>();
        if (jobs != null) {
            jobs.forEach(job -> list.add(toResponse(job)));
        }
        return new PageResponse<>(list, page, size, total);
    }

    /**
     * 备份位点：备份已完成的任务里最大的 {@code window_end}。
     *
     * <p>下一次归档从它往后接着搬；「立即归档」不填备份窗口时就以它为起点。
     */
    @Override
    public Date archiveWatermark() {
        return archiveMapper.selectArchiveWatermark();
    }

    /**
     * 清理位点：清理成功任务里最大的 {@code delete_end}。
     *
     * <p>它只说明「热表里最早还剩到哪儿」——早于这个时间的数据热表里已经没有了，
     * 只剩在 {@code bpm_his_flow_instance}。流程查询<b>不再</b>按它选表：按状态选，
     * 进行中查热表、其它状态查历史表（见 {@link RuntimeServiceImpl#resolveHistoryQuery}）。
     */
    @Override
    public Date queryBefore() {
        return archiveMapper.selectDeleteWatermark();
    }

    // ==================== 两个阶段 ====================

    /**
     * 跑备份 + 清理，并把每一阶段的进度与状态落到流水上。
     *
     * <p>中途失败时 {@link PhaseProgress} 里已经有「做到哪儿」，所以失败的行也能看到
     * 「需要 100 / 已做 40 / 剩 60」，不是只有一个失败标记。
     */
    private void runPhases(BpmArchiveJob job, LocalDateTime[] window, LocalDateTime[] deleteWindow,
                           int batchSize, int maxBatches) {
        PhaseProgress archived = new PhaseProgress();
        PhaseProgress purged = new PhaseProgress();
        boolean backupDone = false;
        String errorMsg = null;
        int status;
        try {
            archivePhase(window[0], window[1], batchSize, maxBatches, archived);
            if (archived.hasMore) {
                // 备份没跑完就不要再删：删的是更早那段，但这一行的状态只能记一件事
                status = BpmArchiveJob.STATUS_ARCHIVE_INCOMPLETE;
            } else {
                backupDone = true;
                status = BpmArchiveJob.STATUS_ARCHIVE_OK;
                // 备份完成先落一次库：清理可能跑很久，中途进程挂掉也能看出「备份已经成功」
                job.setInstanceCount(archived.count);
                job.setArchivePending(0);
                job.setStatus(status);
                archiveMapper.updateJob(job);

                purgePhase(deleteWindow[0], deleteWindow[1], batchSize, maxBatches, purged);
                status = purged.hasMore
                        ? BpmArchiveJob.STATUS_PURGE_INCOMPLETE
                        : BpmArchiveJob.STATUS_PURGE_OK;
            }
        } catch (ArchiveMismatchException e) {
            // 两边对不上：这个窗口一条都不删，位点不动，下次重跑同一窗口
            errorMsg = truncate(e.getMessage());
            status = BpmArchiveJob.STATUS_PURGE_FAILED;
            log.warn("流程归档已跳过删除：{}", e.getMessage());
        } catch (RuntimeException e) {
            // 失败的那一批已回滚，前面的批次照常保留；位点不动，下次从同一窗口重来
            errorMsg = truncate(e.getClass().getSimpleName() + ": " + e.getMessage());
            status = backupDone
                    ? BpmArchiveJob.STATUS_PURGE_FAILED
                    : BpmArchiveJob.STATUS_ARCHIVE_FAILED;
            log.warn("流程归档失败：备份窗口 [{}, {})，已复制 {} 个实例",
                    ArchiveTimes.display(window[0]), ArchiveTimes.display(window[1]), archived.count, e);
        }

        int archiveTotal = job.getArchiveTotal() == null ? 0 : job.getArchiveTotal();
        int purgeTotal = purged.total;
        job.setInstanceCount(archived.count);
        job.setArchivePending(Math.max(0, archiveTotal - archived.count));
        job.setDeletedCount(purged.count);
        job.setPurgeTotal(purgeTotal);
        job.setPurgePending(Math.max(0, purgeTotal - purged.count));
        job.setStatus(status);
        job.setErrorMsg(errorMsg);
        job.setFinishAt(new Date());
        archiveMapper.updateJob(job);

        if (errorMsg == null) {
            log.info("流程归档完成（{}）：备份窗口 [{}, {}) 复制 {} / {} 个实例，清理窗口 [{}, {}) 删除 {} / {} 个实例",
                    BpmArchiveJob.statusText(status),
                    ArchiveTimes.display(window[0]), ArchiveTimes.display(window[1]), archived.count, archiveTotal,
                    ArchiveTimes.display(deleteWindow[0]), ArchiveTimes.display(deleteWindow[1]),
                    purged.count, purgeTotal);
        }
    }

    /**
     * 分批复制，直到窗口内取空或撞到批数上限
     */
    private void archivePhase(LocalDateTime start, LocalDateTime end, int batchSize, int maxBatches,
                              PhaseProgress progress) {
        if (!end.isAfter(start)) {
            return;
        }
        Date from = ArchiveTimes.toDate(start);
        Date to = ArchiveTimes.toDate(end);

        // 目标季度的分表先备好，而且必须放在事务外：CREATE TABLE 在 MySQL 里会隐式提交，
        // 混在事务里会把已经写进去的批次提前提交，出错时回滚不干净。
        hisTableService.ensureQuarter(from);
        hisTableService.ensureQuarter(to);

        for (int round = 0; round < maxBatches; round++) {
            Integer done = transactionTemplate.execute(status -> copyBatch(from, to, batchSize));
            int count = done == null ? 0 : done;
            if (count == 0) {
                progress.hasMore = false;
                break;
            }
            progress.count += count;
            // 这一批取满了，说明窗口内很可能还有；取不满就是搬完了
            progress.hasMore = count >= batchSize;
            if (!progress.hasMore) {
                break;
            }
        }
    }

    /**
     * 单批复制：实例 + 名下的任务 / 候选池 / 轨迹 / 日志
     *
     * @return 这一批复制的实例数（不是明细行数）
     */
    private int copyBatch(Date start, Date end, int batchSize) {
        List<Long> instanceIds = archiveShardingMapper.selectInstanceIdsInWindow(start, end, batchSize);
        if (instanceIds.isEmpty()) {
            return 0;
        }
        copyToHistory(instanceIds);
        return instanceIds.size();
    }

    /**
     * 把一批实例连同明细搬进历史表。
     *
     * <p><b>为什么不是一条 {@code INSERT ... SELECT}：</b>源表按 tenant_id 分三张、
     * 目标表按完成时间分季度，两套分片规则不一样，ShardingSphere 改写不了这种语句。
     * 这里先取成对象、把分片时间补进每一行，再批量写 —— 路由跟着每行的分片键走，
     * 一批里混了两个季度也不会写错表。
     *
     * <p><b>分片时间怎么补：</b>主表用实例自己的 {@code end_time}，四张子表用
     * 「所属实例的 end_time」，这样子和主表落在同一个季度表里，按实例聚合不用跨片。
     * 候选池只能通过 {@code biz_task_id} 绕到任务上，所以先建一张「任务 id → 完成时间」的表。
     *
     * @return 实例表这次真正插入的行数（重复触发时是 0）
     */
    private int copyToHistory(List<Long> instanceIds) {
        List<SysFlowInstance> instances = archiveShardingMapper.selectInstancesByIds(instanceIds);
        if (instances.isEmpty()) {
            return 0;
        }

        List<String> procInstIds = new ArrayList<>(instances.size());
        Map<String, Date> completeTimeByProcInst = new HashMap<>(instances.size());
        for (SysFlowInstance instance : instances) {
            instance.setInstanceCompleteTime(instance.getEndTime());
            if (instance.getFlowableInstanceId() != null) {
                procInstIds.add(instance.getFlowableInstanceId());
                completeTimeByProcInst.put(instance.getFlowableInstanceId(), instance.getEndTime());
            }
        }

        int inserted = archiveShardingMapper.insertInstanceHisBatch(instances);
        if (procInstIds.isEmpty()) {
            return inserted;
        }

        List<BizTask> tasks = archiveShardingMapper.selectTasksByProcInstIds(procInstIds);
        if (!tasks.isEmpty()) {
            Map<Long, Date> completeTimeByTaskId = new HashMap<>(tasks.size());
            for (BizTask task : tasks) {
                Date completeTime = completeTimeByProcInst.get(task.getFlowProcInstId());
                task.setInstanceCompleteTime(completeTime);
                if (task.getId() != null) {
                    completeTimeByTaskId.put(task.getId(), completeTime);
                }
            }
            archiveShardingMapper.insertTaskHisBatch(tasks);

            List<Long> taskIds = new ArrayList<>(completeTimeByTaskId.keySet());
            List<BizTaskCandidate> candidates = archiveShardingMapper.selectCandidatesByTaskIds(taskIds);
            if (!candidates.isEmpty()) {
                for (BizTaskCandidate candidate : candidates) {
                    candidate.setInstanceCompleteTime(completeTimeByTaskId.get(candidate.getBizTaskId()));
                }
                archiveShardingMapper.insertCandidateHisBatch(candidates);
            }
        }

        List<BizActivity> activities = archiveShardingMapper.selectActivitiesByProcInstIds(procInstIds);
        if (!activities.isEmpty()) {
            for (BizActivity activity : activities) {
                activity.setInstanceCompleteTime(completeTimeByProcInst.get(activity.getFlowProcInstId()));
            }
            archiveShardingMapper.insertActivityHisBatch(activities);
        }

        List<BizTaskLog> taskLogs = archiveShardingMapper.selectTaskLogsByProcInstIds(procInstIds);
        if (!taskLogs.isEmpty()) {
            for (BizTaskLog taskLog : taskLogs) {
                taskLog.setInstanceCompleteTime(completeTimeByProcInst.get(taskLog.getFlowProcInstId()));
            }
            archiveShardingMapper.insertTaskLogHisBatch(taskLogs);
        }

        return inserted;
    }

    /**
     * 删除窗口：先比对两边 id，一致才删
     */
    private void purgePhase(LocalDateTime start, LocalDateTime end, int batchSize, int maxBatches,
                            PhaseProgress progress) {
        if (!end.isAfter(start)) {
            return;
        }
        Date from = ArchiveTimes.toDate(start);
        Date to = ArchiveTimes.toDate(end);

        List<Long> archivedIds = archiveShardingMapper.selectHisInstanceIdsInWindow(from, to);
        List<Long> hotIds = archiveShardingMapper.selectRuInstanceIdsInWindow(from, to);
        progress.total = hotIds.size();
        if (hotIds.isEmpty()) {
            // 上次已经删完了（重跑），或者这段本来就没有数据
            return;
        }

        // 只有「热表有、历史表没有」才算对不上：删了就真丢了。
        // 反过来历史表多出来的，是上一次已经删过的那部分，属于正常。
        Set<Long> archived = new HashSet<>(archivedIds);
        List<Long> notArchived = new ArrayList<>();
        for (Long id : hotIds) {
            if (!archived.contains(id)) {
                notArchived.add(id);
            }
        }
        if (!notArchived.isEmpty()) {
            throw new ArchiveMismatchException(start, end, archivedIds.size(), hotIds.size(), notArchived);
        }

        int rounds = 0;
        for (int i = 0; i < hotIds.size(); i += batchSize) {
            if (rounds++ >= maxBatches) {
                progress.hasMore = true;
                break;
            }
            List<Long> chunk = hotIds.subList(i, Math.min(i + batchSize, hotIds.size()));
            Integer count = transactionTemplate.execute(status -> purgeChunk(chunk));
            progress.count += count == null ? 0 : count;
        }
    }

    /**
     * 单批删除：子表倒着删，实例 id 已在清理阶段比对过「确实都归档了」
     *
     * <p>分表之后不能再 JOIN 历史表删（跨分片规则的多表 DELETE 同样改写不了），
     * 改成单表条件删：ShardingSphere 广播到三张分表，各自按条件删自己那份。
     */
    private int purgeChunk(List<Long> instanceIds) {
        List<String> procInstIds = archiveShardingMapper.selectProcInstIds(instanceIds);
        if (!procInstIds.isEmpty()) {
            List<Long> taskIds = archiveShardingMapper.selectTaskIdsByProcInstIds(procInstIds);
            if (!taskIds.isEmpty()) {
                archiveShardingMapper.deleteCandidatesByTaskIds(taskIds);
            }
            archiveShardingMapper.deleteTaskLogsByProcInstIds(procInstIds);
            archiveShardingMapper.deleteActivitiesByProcInstIds(procInstIds);
            if (!taskIds.isEmpty()) {
                archiveShardingMapper.deleteTasksByIds(taskIds);
            }
        }
        return archiveShardingMapper.deleteInstancesByIds(instanceIds);
    }

    // ==================== 窗口推算 ====================

    /**
     * 备份窗口：接上一次的位点往后一天；首次（没有位点）默认回补昨天一整天。
     * 只给一头时，另一头按一天补齐。
     *
     * <p>窗口右端不会越过「今天 0 点」—— 今天的实例还在被人查、被人审批，
     * 现在就搬走等于「查不到」，所以留给明天的任务。
     */
    private LocalDateTime[] resolveArchiveWindow(ArchiveRunRequest request) {
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        LocalDateTime start = ArchiveTimes.toLocalDateTime(request == null ? null : request.getWindowStart());
        LocalDateTime end = ArchiveTimes.toLocalDateTime(request == null ? null : request.getWindowEnd());
        boolean explicit = start != null || end != null;

        if (start == null && end == null) {
            LocalDateTime watermark = ArchiveTimes.toLocalDateTime(archiveWatermark());
            start = watermark != null ? watermark : todayStart.minusDays(1);
            end = start.plusDays(1);
        } else if (start == null) {
            start = end.minusDays(1);
        } else if (end == null) {
            end = start.plusDays(1);
        }

        if (end.isAfter(todayStart)) {
            if (explicit && !start.isBefore(todayStart)) {
                throw new BizException("ARCHIVE-400", "bpm.error.window.start.invalid");
            }
            end = todayStart;
        }
        if (!end.isAfter(start)) {
            // 已经追到最新：窗口退化成空，本次没有要搬的数据
            end = start;
        }
        return new LocalDateTime[]{start, end};
    }

    /**
     * 清理窗口 = 备份窗口整体往前推 {@code retentionDays} 天。
     *
     * <p>重跑历史任务时会显式传 deleteStart / deleteEnd（还原当时那个窗口），
     * 这种情况直接采用，不再按今天的保留天数重算、也不再被位点 / 起点改写。
     *
     * <p>自动推算时有两个约束，都是为了「删掉的一定有副本」：
     * <ul>
     *   <li>不能早于上一个清理位点（防手工补跑重复比对已删过的窗口）；</li>
     *   <li>不能早于第一次备份的起点 —— 首次上线时一周前的数据从来没被备份过，
     *       直接删就是真空了，这一段直接跳过（等备份位点覆盖过来自然会删）。</li>
     * </ul>
     */
    private LocalDateTime[] resolveDeleteWindow(LocalDateTime archiveStart, LocalDateTime archiveEnd,
                                                int retentionDays, ArchiveRunRequest request) {
        LocalDateTime explicitStart = ArchiveTimes.toLocalDateTime(
                request == null ? null : request.getDeleteStart());
        LocalDateTime explicitEnd = ArchiveTimes.toLocalDateTime(
                request == null ? null : request.getDeleteEnd());
        if (explicitStart != null && explicitEnd != null) {
            return explicitEnd.isAfter(explicitStart)
                    ? new LocalDateTime[]{explicitStart, explicitEnd}
                    : new LocalDateTime[]{explicitStart, explicitStart};
        }

        LocalDateTime start = archiveStart.minusDays(retentionDays);
        LocalDateTime end = archiveEnd.minusDays(retentionDays);

        LocalDateTime mark = ArchiveTimes.toLocalDateTime(queryBefore());
        if (mark != null && mark.isAfter(start)) {
            start = mark;
        }
        LocalDateTime floor = ArchiveTimes.toLocalDateTime(archiveMapper.selectArchiveFloor());
        if (floor == null) {
            // 还没有任何成功的备份：热表里的数据一条副本都没有，这个窗口整个不算
            start = end;
        } else if (start.isBefore(floor)) {
            start = floor;
        }
        if (!end.isAfter(start)) {
            start = end;
        }
        return new LocalDateTime[]{start, end};
    }

    // ==================== 其它 ====================

    private ArchiveRunResponse toResponse(BpmArchiveJob job) {
        ArchiveRunResponse response = new ArchiveRunResponse();
        response.setJobId(job.getId());
        response.setWindowStart(job.getWindowStart());
        response.setWindowEnd(job.getWindowEnd());
        response.setDeleteStart(job.getDeleteStart());
        response.setDeleteEnd(job.getDeleteEnd());
        response.setArchiveTotal(nullToZero(job.getArchiveTotal()));
        response.setInstanceCount(nullToZero(job.getInstanceCount()));
        response.setArchivePending(nullToZero(job.getArchivePending()));
        response.setPurgeTotal(nullToZero(job.getPurgeTotal()));
        response.setDeletedCount(nullToZero(job.getDeletedCount()));
        response.setPurgePending(nullToZero(job.getPurgePending()));
        int status = job.getStatus() == null ? BpmArchiveJob.STATUS_RUNNING : job.getStatus();
        response.setStatus(status);
        response.setStatusText(BpmArchiveJob.statusText(status));
        response.setErrorMsg(job.getErrorMsg());
        response.setStartAt(job.getStartAt());
        response.setFinishAt(job.getFinishAt());
        return response;
    }

    private static int nullToZero(Integer value) {
        return value == null ? 0 : value;
    }

    private static int clamp(Integer value, int defaultValue, int min, int max) {
        if (value == null) {
            return defaultValue;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static String truncate(String message) {
        if (message == null) {
            return null;
        }
        return message.length() <= ERROR_MSG_MAX_LENGTH ? message : message.substring(0, ERROR_MSG_MAX_LENGTH);
    }

    /**
     * 一个阶段的进度：这个阶段一共要处理多少个、已经处理了多少个、是否还有剩余。
     *
     * <p>用可变对象而不是返回值，是为了中途抛异常时还能把「已经做了多少」写进流水。
     */
    private static final class PhaseProgress {

        private int total;

        private int count;

        private boolean hasMore;
    }
}
