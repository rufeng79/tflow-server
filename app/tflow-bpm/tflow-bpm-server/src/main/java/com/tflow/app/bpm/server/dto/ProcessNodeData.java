package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;
import java.util.Map;

/**
 * §13.13 节点轨迹上的一行（一个节点的一次到达）
 *
 * <p>开始节点由实例数据组装（{@code end_time} 与 {@code start_time} 相同，开始事件瞬时通过）；
 * userTask 读 {@code bpm_ru_task}：{@code start_time = create_time}，
 * {@code end_time = complete_time}（还在跑 / 待认领时为 null）。
 *
 * <p>会签 / 并行时同一节点会按签核人拆成多行。
 */
@Data
public class ProcessNodeData {

    /** 节点类型：开始事件 */
    public static final String NODE_TYPE_START = "startEvent";

    /** 节点类型：审批用户任务 */
    public static final String NODE_TYPE_USER_TASK = "userTask";

    /** 任务状态：跳过（没有可用的处理人，节点被自动跳过） */
    public static final int TASK_STATUS_SKIPPED = 6;

    /**
     * 节点类型：{@code startEvent} / {@code userTask}，以及自动执行的节点类型
     * （{@code serviceTask} / {@code scriptTask} / {@code callActivity} 等）。
     *
     * <p>自动节点没有 {@code bpm_ru_task}，字段只填名称与起止时间 ——
     * {@link #assignee} / {@link #taskStatus} / {@link #approveResult} 都为空，
     * 前端把「不是 startEvent / userTask」的值一律按「系统自动执行」展示。
     */
    private String nodeType;

    /**
     * 业务任务 id（{@code bpm_ru_task.id}）；开始节点为空
     *
     * <p>查节点附件用它：{@code GET /files?bizType=task&bizIds=} 里的 bizIds
     * 就是这个值，不是 Flowable 的 taskId。
     */
    private Long bizTaskId;

    /** 节点名称，如「开始」「直接主管」 */
    private String nodeName;

    /** 处理人登录名；候选池任务还没人认领时为空 */
    private String assignee;

    /** 节点到达时间 */
    private Date startTime;

    /** 节点离开时间；未处理完为空 */
    private Date endTime;

    /**
     * 任务状态（{@code bpm_ru_task.task_status}）
     *
     * <p>0 待认领 / 1 处理中 / 2 已完成 / 3 驳回 / 5 终止 / 6 跳过。
     * 开始节点没有任务，为空。
     *
     * <p>前端据此区分「还没人认领」和「没有处理人、被自动跳过」（{@link #TASK_STATUS_SKIPPED}）——
     * 两者 {@code assignee} 都为空，只看 {@code assignee} 会把跳过误显示成待认领。
     */
    private Integer taskStatus;

    /**
     * 审批备注（{@code bpm_ru_task.remark}）
     *
     * <p>审批提交时写审批意见；跳过时写跳过原因（「无匹配处理人，自动跳过」）。
     * 开始节点没有任务，为空 —— 发起备注在 13.12 的发起节点变量里（{@code start_remark}）。
     */
    private String remark;

    /**
     * 处理结果（{@code bpm_ru_task.approve_result}）：{@code pass} / {@code return} /
     * {@code reject} / {@code skip} 等
     *
     * <p>只在 {@link #taskStatus} = 3 时才有区分意义 —— 驳回（{@code return}）与
     * 拒绝（{@code reject}）都是「驳回」状态，前端按这个字段决定时间轴的颜色
     * （驳回黄、拒绝红、通过绿、跳过灰）。开始节点 / 未处理完为空。
     */
    private String approveResult;

    /**
     * 执行上下文（仅自动节点）：{@code {"input": {...}, "output": {...}}}
     *
     * <p>{@code input} 是进入节点时的流程变量快照，{@code output} 是执行后新增 / 变化的变量
     * （{@code bpm_ru_activity.context_json}）。敏感键名已掩码、超长值已截断。
     * userTask / 开始节点为空 —— 审批节点的上下文看 13.12 的 {@code variables} 与 {@code remark}。
     */
    private Map<String, Object> context;
}
