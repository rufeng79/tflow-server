package com.tflow.app.bpm.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 流程定义 - 用户任务节点配置（{@code bpm_process_def_node}）。
 *
 * <p>部署时从 BPMN XML 解析出来：每个 userTask 一行，节点上的办理人配置、
 * 会签配置、表单 key、自定义扩展属性都落在这一行。
 * 运行时 {@code bpm_ru_task} 就是按它投影出任务和候选池的。
 */
@Data
@TableName("bpm_process_def_node")
public class BpmnProcessDefNode {

    /**
     * 审批人类型：固定用户
     */
    public static final String ASSIGNEE_TYPE_FIXED = "fixed";

    /**
     * 审批人类型：表达式（如 {@code ${flowUtils.director(applyUserId)}}）
     */
    public static final String ASSIGNEE_TYPE_EXPRESSION = "expression";

    /**
     * 审批人类型：候选池（没写办理人，只写了候选用户 / 候选组）
     */
    public static final String ASSIGNEE_TYPE_EMPTY = "empty";

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** Flowable 流程定义 id（带版本），如 {@code leave-approval:1:4} */
    private String procDefId;

    /** 流程定义 key（业务侧 flowKey） */
    private String procDefKey;

    /** 流程版本号（业务侧版本号） */
    private Integer procDefVersion;

    /** BPMN 里的节点 id，如 {@code Task_1ah74bv} */
    private String nodeId;

    /** 节点定义 key（Flowable 原生 key，与 nodeId 相同） */
    private String nodeKey;

    /** 节点名称，如「二级审批」 */
    private String nodeName;

    /** 节点类型，如 {@code userTask} */
    private String nodeType;

    /** 审批人类型：fixed / expression / empty */
    private String assigneeType;

    /** 审批人表达式或固定值 */
    private String assigneeValue;

    /** 是否多实例会签：0 否 / 1 是 */
    private Integer isMultiInstance;

    /** 多实例集合表达式 */
    private String multiCollection;

    /** 多实例循环变量名 */
    private String multiElementVar;

    /** 会签完成条件 */
    private String multiCompletionCondition;

    /** 多实例类型：parallel 并行 / sequential 串行 */
    private String multiInstanceType;

    /** 表单标识 */
    private String formKey;

    /** 节点上的全部自定义扩展属性（JSON） */
    private String extensionJson;

    /** 是否允许驳回 */
    private Integer allowReject;

    /** 是否允许退回上一步 */
    private Integer allowBack;

    /** 是否支持退回到任意节点 */
    private Integer allowRollbackToAny;

    /** 固定驳回目标节点 key */
    private String rejectTargetNodeKey;

    /** 节点排序 */
    private Integer sort;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}
