package com.tflow.app.bpm.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.tflow.app.bpm.server.support.sharding.ShardingTables;
import lombok.Data;

import java.util.Date;

/**
 * 业务任务投影表（{@code bpm_ru_task}）。
 *
 * <p>Flowable 的任务只表达「引擎视角」的任务；这张表是业务视角的：
 * 带上业务单据 key、候选池、审批结果，业务系统直接查这张表做待办 / 已办。
 *
 * <p>任务创建时写入（write-through），审批完成时更新状态。
 */
@Data
@TableName(ShardingTables.RU_TASK)
public class BizTask {

    /** 状态：待认领（候选池模式，还没认领） */
    public static final int STATUS_PENDING = 0;

    /** 状态：处理中 */
    public static final int STATUS_PROCESSING = 1;

    /** 状态：已完成 */
    public static final int STATUS_COMPLETED = 2;

    /** 状态：驳回 */
    public static final int STATUS_REJECTED = 3;

    /** 状态：撤销 */
    public static final int STATUS_CANCELLED = 4;

    /** 状态：终止 */
    public static final int STATUS_TERMINATED = 5;

    /**
     * 状态：跳过（没有可用的处理人，节点被自动跳过）
     *
     * <p>与「已完成」分开记：跳过没有真人审批，审计上必须能一眼看出来。
     * {@code approveResult} 同时写 {@code skip}，备注写跳过原因。
     */
    public static final int STATUS_SKIPPED = 6;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** Flowable 原生 taskId，唯一关联 ID */
    private String flowTaskId;

    /** 流程实例 id（Flowable） */
    private String flowProcInstId;

    /** 流程定义 id（Flowable 的 procDefId，带版本） */
    private String flowDefId;

    /** 流程定义 key（业务侧 flowKey） */
    private String flowDefKey;

    /** 节点定义 key（Flowable taskDefinitionKey） */
    private String taskDefKey;

    /** 节点名称，如「二级审批」 */
    private String taskName;

    /**
     * 节点表单标识（BPMN userTask 上的 {@code flowable:formKey}）
     *
     * <p>前端拿它去 {@code bpm_form} 里找表单 schema，不用再解析 BPMN。
     */
    private String formKey;

    /**
     * 任务处理时写入的流程变量快照（JSON 字符串）
     *
     * <p>任务被审批提交时写一份 —— 待办详情看到的还是实时变量，
     * 已办 / 历史节点看到的是提交那一刻的快照，不用每次回查 Flowable。
     */
    private String variables;

    /**
     * 节点允许的操作 —— 原始配置 JSON 数组字符串
     *
     * <p>配置来自 BPMN 节点 {@code extensionElements} 里的 {@code <flowable:operation .../>}，
     * 原样存下来，前端可以直接渲染按钮：
     * <pre>
     * [{"name":"通过","code":"pass","buttonType":"primary","icon":"CheckCircleOutlined"}]
     * </pre>
     */
    private String operations;

    /**
     * 该审批节点提交的附件 id 数组（JSON 字符串，元素是 {@code bpm_file.id}）
     *
     * <p>审批提交时写，和 {@link #variables} 一样属于「这次处理的结果」。
     * 实例附件聚合、节点详情都读这一列；{@code bpm_file.biz_type/biz_id}
     * 保留作为反向索引。
     */
    private String attachmentIds;

    /** 业务单据 key，如请假单 id */
    private String businessKey;

    /** 业务类型：leave / purchase … */
    private String businessType;

    /**
     * 认领人 —— 用户的登录名（{@code sys_user.username}）
     *
     * <p>为空 = 还没认领（候选池模式）。
     */
    private String assignee;

    /** 任务状态：0 待认领 / 1 处理中 / 2 已完成 / 3 驳回 / 4 撤销 / 5 终止 / 6 跳过 */
    private Integer taskStatus;

    /**
     * 处理人是否就是发起人：0 否 / 1 是
     *
     * <p>建任务时按登录名比对写死，与策略无关 —— 审计上要能查出「自己批自己」。
     * 策略 {@code bpm.approval.same-assignee-policy} 为 {@code auto_pass} 时这类任务
     * 会被立即自动通过（{@code approveResult=pass} + 备注「发起人自审，自动通过」）；
     * 为 {@code mark} 时前端据此显示「本人自审」。
     */
    private Integer sameAsStarter;

    /** 到期时间 */
    private Date dueTime;

    /** 任务创建时间 */
    private Date createTime;

    /** 认领时间 */
    private Date claimTime;

    /** 完成时间 */
    private Date completeTime;

    /** 审批结果：agree / reject（与 {@code ApprovalParams.action} 一致） */
    private String approveResult;

    /** 审批备注 */
    private String remark;

    /**
     * 归档到历史表时带过去的分片时间（= 所属实例的 {@code end_time}）。
     *
     * <p>热表没有这一列，只有复制进 {@code bpm_his_task} 时才填，子表靠它跟主表落在同一个季度。
     */
    @TableField(exist = false)
    private Date instanceCompleteTime;
}
