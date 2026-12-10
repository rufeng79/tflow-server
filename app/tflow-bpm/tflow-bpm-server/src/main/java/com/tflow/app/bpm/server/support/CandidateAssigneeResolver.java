package com.tflow.app.bpm.server.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.tflow.app.bpm.server.entity.BizActivity;
import com.tflow.app.bpm.server.entity.BizTask;
import com.tflow.app.bpm.server.entity.BizTaskCandidate;
import com.tflow.app.bpm.server.mapper.sharding.BizActivityMapper;
import com.tflow.app.bpm.server.mapper.sharding.BizTaskCandidateMapper;
import com.tflow.app.bpm.server.mapper.sharding.BizTaskMapper;
import com.tflow.app.sys.api.dto.CandidateSelector;
import com.tflow.app.sys.api.feign.UserFeignClient;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.TaskService;
import org.flowable.task.api.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 候选池 → 具体处理人：任务创建时把「谁能处理这个节点」落到人头上。
 *
 * <p>由 {@link BizTaskEventListener} 在 {@code TASK_CREATED} 里驱动，处理三种情况：
 * <ul>
 *   <li><b>一个都不匹配</b>（候选人离职 / 部门撤了 / 职级没人）→ 自动跳过该节点，留痕</li>
 *   <li><b>只匹配到一个人</b> → 直接设为 assignee，不用等人认领</li>
 *   <li><b>匹配到多个</b> → 什么都不做，留在候选池里等认领（原有行为）</li>
 * </ul>
 *
 * <p>只处理 <b>assignee 为空</b> 的任务：节点上写了固定处理人（指定人 / 直接主管）的，
 * 由 BPMN 自己算，这里不插手。
 *
 * <p><b>跳过只在「节点本来配了候选」时才会发生</b>：一条候选配置都没有的节点属于配置错误
 * （比如画流程图时忘了选人），这时只记 error、不跳过 —— 悄悄把一个审批节点跳过，
 * 比卡住等人处理严重得多。
 *
 * <p>候选解析交给 sys（{@link UserFeignClient#resolveCandidates}）：职务按「组织范围内有没有这个岗位」
 * 找在岗的人。解析失败（sys 挂了 / 超时）也按「不跳过」处理，任务留在待认领。
 */
@Component
@Slf4j
public class CandidateAssigneeResolver {

    /**
     * 跳过时写的审批动作 —— {@code BizTaskWriter} 按它把任务标成 skip
     */
    public static final String SKIP_ACTION = "skip";

    /**
     * 跳过时写进任务备注的原因
     */
    public static final String SKIP_COMMENT = "无匹配处理人，自动跳过";

    /**
     * 审批动作 / 备注的变量名，写进流程变量时按节点加前缀
     */
    private static final String VAR_ACTION = "action";

    private static final String VAR_COMMENT = "comment";

    private final BizTaskCandidateMapper candidateMapper;
    private final BizTaskMapper bizTaskMapper;
    private final BizActivityMapper bizActivityMapper;

    /**
     * 引擎服务懒取 —— 本类挂在引擎级监听器上，直接注入会形成
     * 「ProcessEngine → Configurer → 监听器 → 本类 → TaskService → ProcessEngine」的环
     */
    private final ObjectProvider<TaskService> taskServiceProvider;

    /**
     * 候选解析（sys 内部接口）
     */
    private final UserFeignClient userFeignClient;

    public CandidateAssigneeResolver(BizTaskCandidateMapper candidateMapper,
                                     BizTaskMapper bizTaskMapper,
                                     BizActivityMapper bizActivityMapper,
                                     ObjectProvider<TaskService> taskServiceProvider,
                                     UserFeignClient userFeignClient) {
        this.candidateMapper = candidateMapper;
        this.bizTaskMapper = bizTaskMapper;
        this.bizActivityMapper = bizActivityMapper;
        this.taskServiceProvider = taskServiceProvider;
        this.userFeignClient = userFeignClient;
    }

    /**
     * 解析候选池并落处理人。
     *
     * @return 唯一匹配到的处理人登录名；没解析出人（多人 / 没人 / 已指定 / 解析失败）时返回 {@code null}
     */
    public String resolve(Task task) {
        if (task == null || task.getId() == null) {
            return null;
        }
        if (task.getAssignee() != null && !task.getAssignee().isBlank()) {
            // 节点上写了固定处理人，不走候选池
            return null;
        }

        List<BizTaskCandidate> candidates = candidateMapper.selectList(
                new LambdaQueryWrapper<BizTaskCandidate>()
                        .eq(BizTaskCandidate::getFlowTaskId, task.getId()));
        if (candidates.isEmpty()) {

            skip(task, 0);

            // 没有候选配置 = 节点配错了（设计器里没选人）。跳过会把一个审核节点悄悄吃掉，
            // 这里只报错，任务留在待认领，让人能看见
            log.warn("任务既没有指定处理人也没有候选配置，请检查流程节点: task={} node={} instance={}",
                    task.getId(), task.getTaskDefinitionKey(), task.getProcessInstanceId());
            return null;
        }

        // 候选类型只认 1 用户 / 3 职务 / 4 职级。老流程上残留的「候选角色」现在入库是未知类型：
        // 这种候选解析不出人，但也不能当成「没人」跳过 —— 任务留在候选池，认领照常能匹配
        for (BizTaskCandidate candidate : candidates) {
            Integer type = candidate.getCandidateType();
            if (type == null || (type != BizTaskCandidate.TYPE_USER
                    && type != BizTaskCandidate.TYPE_POSITION
                    && type != BizTaskCandidate.TYPE_LEVEL)) {
                log.error("任务上有未知候选类型，放弃自动指派（任务留在待认领）: task={} node={} type={}",
                        task.getId(), task.getTaskDefinitionKey(), type);
                return null;
            }
        }

        List<String> users;
        try {
            users = userFeignClient.resolveCandidates(toSelectors(candidates));
        } catch (Exception e) {
            // 解析不出来的原因是系统问题而不是「没人」，不能跳过
            log.error("候选池解析失败，任务留在待认领: task={} node={}",
                    task.getId(), task.getTaskDefinitionKey(), e);
            return null;
        }

        if (users == null || users.isEmpty()) {
            skip(task, candidates.size());
            return null;
        }
        if (users.size() == 1) {
            String assignee = users.get(0);
            assign(task, assignee);
            return assignee;
        }
        log.debug("候选池匹配到 {} 个处理人，留在待认领: task={}", users.size(), task.getId());
        return null;
    }

    /**
     * 把候选行转成 sys 的查询条件（值都已经带组织前缀，这里只拆出标识部分）
     */
    private List<CandidateSelector> toSelectors(List<BizTaskCandidate> candidates) {
        List<CandidateSelector> selectors = new ArrayList<>(candidates.size());
        for (BizTaskCandidate candidate : candidates) {
            CandidateSelector selector = new CandidateSelector();
            selector.setType(candidate.getCandidateType());
            selector.setOrgType(candidate.getCandidateOrgType());
            selector.setOrgId(candidate.getCandidateOrgId());
            // 候选用户是裸登录名，其余是「组织id:标识」
            selector.setValue(candidate.getCandidateType() != null
                    && candidate.getCandidateType() == BizTaskCandidate.TYPE_USER
                    ? candidate.getCandidateCode()
                    : CandidateCodes.codeOf(candidate.getCandidateCode()));
            selectors.add(selector);
        }
        return selectors;
    }

    /**
     * 唯一候选人 → 直接指派（会触发 TASK_ASSIGNED，bpm_ru_task 随之更新）
     */
    private void assign(Task task, String assignee) {
        log.info("候选池只有一个处理人，自动指派: task={} node={} assignee={}",
                task.getId(), task.getTaskDefinitionKey(), assignee);
        taskServiceProvider.getObject().setAssignee(task.getId(), assignee);
    }

    /**
     * 一个处理人都没有 → 按「跳过」完成该节点，留下可审计的记录
     *
     * <p>和自动通过一样投到 agenda 上推迟执行：{@code TASK_CREATED} 派发时任务的活动实例
     * 还没登记完，此刻 complete 会把任务删得不完整。
     */
    private void skip(Task task, int candidateCount) {
        log.warn("候选池解析不到处理人，跳过节点: task={} node={} instance={} 候选数={}",
                task.getId(), task.getTaskDefinitionKey(), task.getProcessInstanceId(), candidateCount);

        String prefix = VariablePrefixes.activityPrefix(task.getTaskDefinitionKey());
        Map<String, Object> variables = new HashMap<>(4);
        variables.put(prefix == null ? VAR_ACTION : prefix + VAR_ACTION, SKIP_ACTION);
        variables.put(prefix == null ? VAR_COMMENT : prefix + VAR_COMMENT, SKIP_COMMENT);

        DeferredOperations.runAfterCurrentOperation(() -> {
            taskServiceProvider.getObject().complete(task.getId(), variables);

            // 留痕兜底：TASK_COMPLETED 事件会把 action / comment 写回 bpm_ru_task，
            // 万一事件没带过来（或监听器异常被吞），这里按结果再覆一次 ——
            // 「这个节点为什么没审」是审计依据，不能丢
            bizTaskMapper.update(null, new LambdaUpdateWrapper<BizTask>()
                    .eq(BizTask::getFlowTaskId, task.getId())
                    .set(BizTask::getTaskStatus, BizTask.STATUS_SKIPPED)
                    .set(BizTask::getApproveResult, SKIP_ACTION)
                    .set(BizTask::getRemark, SKIP_COMMENT)
                    .set(BizTask::getCompleteTime, new Date()));

            // 轨迹状态同样兜一次：正常情况下 BizActivityWriter 会按回填的 action=skip
            // 把这一行标成「跳过」，这里保证即使事件链断了一环，流程图也不会把这段画成绿色
            bizActivityMapper.update(null, new LambdaUpdateWrapper<BizActivity>()
                    .eq(BizActivity::getTaskId, task.getId())
                    .set(BizActivity::getStatus, BizActivity.STATUS_SKIPPED)
                    .set(BizActivity::getAction, SKIP_ACTION));
        }, task.getId());
    }
}
