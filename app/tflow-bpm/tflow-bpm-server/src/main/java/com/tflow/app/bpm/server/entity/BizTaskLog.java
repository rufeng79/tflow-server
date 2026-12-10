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
 * 任务流转日志（{@code bpm_ru_task_log}）。
 *
 * <p>只记「不产生新任务、也不结束任务」的操作，以及流程级终止：
 * 转办 / 代办 / 代办完成 / 驳回 / 拒绝 / 撤销。正常的通过、跳过已经有
 * {@code bpm_ru_task} 行本身承载，不再单独落日志。
 *
 * <p>这张表只用于展示与审计（审批记录页的「流转日志」），不参与流转判断。
 */
@Data
@TableName(ShardingTables.RU_TASK_LOG)
public class BizTaskLog {

    /** 转办：处理人换成别人 */
    public static final String ACTION_TRANSFER = "transfer";

    /** 代办：委派他人代办 */
    public static final String ACTION_DELEGATE = "delegate";

    /** 代办完成：被委派人办完，任务交回原处理人 */
    public static final String ACTION_DELEGATE_FINISH = "delegate_finish";

    /** 驳回：退回指定节点 */
    public static final String ACTION_RETURN = "return";

    /** 拒绝：终止整个流程 */
    public static final String ACTION_REJECT = "reject";

    /** 撤销：发起人撤销整个流程 */
    public static final String ACTION_CANCEL = "cancel";

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属租户 id，插入时按当前租户上下文自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 流程实例 id（Flowable） */
    private String flowProcInstId;

    /** Flowable 原生 taskId；流程级撤销时为空 */
    private String flowTaskId;

    /** 关联 {@code bpm_ru_task.id}；流程级撤销时为空 */
    private Long bizTaskId;

    /** 节点定义 key（userTask 的 taskDefKey） */
    private String taskDefKey;

    /** 节点名称 */
    private String taskName;

    /** 动作：{@link #ACTION_TRANSFER} 等 */
    private String action;

    /** 发起人（登录名） */
    private String fromUser;

    /** 接收人（登录名）：转办 / 代办时有值 */
    private String toUser;

    /** 驳回目标节点 key */
    private String targetNodeKey;

    /** 驳回目标节点名称 */
    private String targetNodeName;

    /** 意见 / 说明 */
    private String comment;

    private Date createTime;

    /**
     * 归档到历史表时带过去的分片时间（= 所属实例的 {@code end_time}）。
     *
     * <p>日志的 {@code create_time} 是「操作发生的时间」，跟实例结束时间可能跨季度，
     * 拿它分片会和主表错开，所以归档时统一换成实例的结束时间。
     */
    @TableField(exist = false)
    private Date instanceCompleteTime;
}
