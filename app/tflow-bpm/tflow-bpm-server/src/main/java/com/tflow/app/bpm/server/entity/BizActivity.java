package com.tflow.app.bpm.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.tflow.app.bpm.server.support.sharding.ShardingTables;
import lombok.Data;

import java.util.Date;
import java.util.Set;

/**
 * 流程 activity 执行轨迹表（{@code bpm_ru_activity}）。
 *
 * <p>数据来源是 Flowable 引擎事件（{@code ACTIVITY_STARTED} / {@code ACTIVITY_COMPLETED} /
 * {@code ACTIVITY_CANCELLED}），由 {@code BizActivityEventListener} 驱动写入：
 * 每个实例「每进入一次节点」一行。
 *
 * <ul>
 *   <li>会签：同一 {@code activity_id} 并行 n 个人 → n 行，{@code mi_index} 0..n-1</li>
 *   <li>驳回 / 退回重走同一节点 → 再插一行，{@code visit_no} 递增</li>
 * </ul>
 *
 * <p>存的是全类型节点（事件 / 网关 / 服务任务 / 用户任务都在），
 * 不再依赖 {@code ACT_HI_ACTINST}。
 */
@Data
@TableName(ShardingTables.RU_ACTIVITY)
public class BizActivity {

    /** 状态：进行中 */
    public static final int STATUS_RUNNING = 0;

    /** 状态：已完成 */
    public static final int STATUS_COMPLETED = 1;

    /** 状态：已取消（流程终止 / 撤回时把还开着的节点收尾） */
    public static final int STATUS_CANCELLED = 2;

    /**
     * 状态：跳过（候选池没匹配到处理人，节点被自动跳过）
     *
     * <p>与「已完成」分开记：跳过没有人审批过，流程图上要把这个节点和它两端的连线
     * 画成虚线，审计上一眼能看出「这一段是自动过的」。
     *
     * <p>写入方式：任务完成前 {@code BizTaskWriter} 先把 {@code action=skip} 回填到这一行，
     * {@link com.tflow.app.bpm.server.support.BizActivityWriter#onActivityFinished} 据此把
     * 状态从「已完成」改成跳过。
     */
    public static final int STATUS_SKIPPED = 3;

    /**
     * 状态：已拒绝（处理人点了「拒绝」，整个流程就此结束）
     *
     * <p>只用于**接口输出**，不落库：拒绝时任务行是 {@code bpm_ru_task.status = 3}，
     * {@code bpm_ru_activity} 会被流程终止事件写成「已取消」，读的时候按任务行纠正成这个值，
     * 流程图才能把拒绝节点单独画成红色。
     *
     * <p>「驳回」（退回到历史节点）不算 —— 那个节点之后还会重走，仍按已完成上绿色。
     */
    public static final int STATUS_REJECTED = 4;

    /** 元素类型：开始事件 */
    public static final String TYPE_START_EVENT = "startEvent";

    /** 元素类型：用户任务 */
    public static final String TYPE_USER_TASK = "userTask";

    /**
     * 元素类型：连线（sequenceFlow）
     *
     * <p>连线不是 FlowNode，引擎不为它派发 {@code ACTIVITY_STARTED}，
     * 由 {@code SEQUENCEFLOW_TAKEN} 事件写入：进入即完成，{@code start_time = end_time}。
     */
    public static final String TYPE_SEQUENCE_FLOW = "sequenceFlow";

    /**
     * 自动执行的节点类型：没有 {@code bpm_ru_task}，执行上下文记在 {@link #contextJson} 上。
     *
     * <p>网关 / 连线 / 结束事件不算 —— 它们没有「谁在什么时候执行了什么」的语义。
     * 公开出来是给查询用的（{@code in(activityType, AUTO_TYPES)}）。
     */
    public static final Set<String> AUTO_TYPES = Set.of(
            "serviceTask", "scriptTask", "callActivity", "businessRuleTask",
            "sendTask", "receiveTask", "manualTask");

    /** 是否自动执行的节点类型（服务任务 / 脚本任务 / 调用子流程 …） */
    public static boolean isAutoType(String activityType) {
        return activityType != null && AUTO_TYPES.contains(activityType);
    }


    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 流程实例 id（Flowable，不带 PROC- 前缀） */
    private String flowProcInstId;

    /** 流程定义 id（Flowable 的 procDefId，带版本） */
    private String flowDefId;

    /** 流程定义 key（业务侧 flowKey） */
    private String flowDefKey;

    /** BPMN 元素 id（= Flowable activityId，userTask 上就是 taskDefinitionKey） */
    private String activityId;

    /** 元素名称，XML 没写 name 时等于 activityId */
    private String activityName;

    /** BPMN 类型：startEvent / userTask / serviceTask / exclusiveGateway / endEvent … */
    private String activityType;

    /** Flowable executionId，并行分支追溯用 */
    private String executionId;

    /** Flowable taskId（仅 userTask） */
    private String taskId;

    /** {@code bpm_ru_task.id}（仅 userTask） */
    private Long bizTaskId;

    /** 同一 activity 第几次进入（驳回 / 退回重走时递增），从 1 起 */
    private Integer visitNo;

    /** 并行会签里的第几个实例，从 0 起；非会签为 0 */
    private Integer miIndex;

    /** 状态：0 进行中 / 1 已完成 / 2 已取消 / 3 跳过 / 4 已拒绝（仅接口输出） */
    private Integer status;

    /** 处理人 —— 登录名（{@code sys_user.username}），仅 userTask */
    private String assignee;

    /** 处理动作：pass / reject / return，仅 userTask */
    private String action;

    /** 进入节点时间 */
    private Date startTime;

    /** 离开节点时间（进行中为 NULL） */
    private Date endTime;

    /** 耗时毫秒（endTime - startTime） */
    private Long durationMs;

    /** 业务单据 key（冗余，按单据串轨迹） */
    private String businessKey;

    /** 业务类型（冗余） */
    private String businessType;

    /**
     * 执行上下文（JSON）：{@code {"input": {...}, "output": {...}}}，仅自动节点
     *
     * <p>{@code input} 是进入节点时的流程变量快照，{@code output} 是执行后新增 / 变化的变量；
     * 敏感键名（password / token …）脱敏、单值与整体都截断后再落库。
     * userTask / 网关 / 连线为空 —— 审批节点的上下文在 {@code bpm_ru_task.variables} 里。
     */
    private String contextJson;

    /**
     * 归档到历史表时带过去的分片时间（= 所属实例的 {@code end_time}）。
     *
     * <p>轨迹自己的 {@code end_time} 是「离开节点的时间」，进行中为空，不能拿它分片；
     * 这个值在归档时统一从实例带过来。
     */
    @TableField(exist = false)
    private Date instanceCompleteTime;
}
