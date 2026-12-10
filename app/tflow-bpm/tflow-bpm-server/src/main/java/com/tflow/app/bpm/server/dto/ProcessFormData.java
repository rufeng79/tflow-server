package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.HashMap;
import java.util.Map;

/**
 * §13.12 节点表单数据（详情页时间线上的一个节点）
 */
@Data
public class ProcessFormData {

    /** 节点类型：start 发起节点 / approval 审批节点 */
    public static final String NODE_TYPE_START = "start";
    public static final String NODE_TYPE_APPROVAL = "approval";

    /** 节点类型：start / approval */
    private String nodeType;

    /** 节点名称，如「直接主管」「发起申请」 */
    private String nodeName;

    /** 节点 id —— BPMN 元素 id（开始事件 id / userTask 的 taskDefinitionKey） */
    private String nodeId;

    /**
     * 对应的业务任务 id（{@code bpm_ru_task.id}）；发起节点为空
     *
     * <p>会签 / 并行时同一个 {@link #nodeId} 会出现多条（每人一条），
     * {@code nodeId} 不足以区分，前端拿它做列表的唯一 key。
     */
    private Long bizTaskId;

    /**
     * 处理人登录名；发起节点是发起人，待认领 / 被自动跳过的审批节点为空
     *
     * <p>与 13.13 的 {@code nodeData[].assignee} 同口径（都是登录名，不做展示名转换）。
     */
    private String assignee;

    /** 该节点的表单 schema（{@code bpm_form.form_schema} 原样返回，JSON 字符串） */
    private String formSchema;

    /**
     * 该节点提交的变量（键已去掉前缀）
     *
     * <p>库里存的是带前缀的键 —— 发起节点 {@code start_field}、审批节点
     * {@code Activity_xxx_field}（见 {@code VariablePrefixes}），接口返回前会去掉，
     * 前端拿到的就是表单里的原始字段名，包括 {@code action} / {@code comment}。
     *
     * <p>审批节点是审批提交那一刻的快照（{@code bpm_ru_task.variables}）；
     * 发起节点是实例上的变量里 {@code start_} 前缀的那部分。节点还没提交过时是空对象。
     */
    private Map<String, Object> variables = new HashMap<>();

    /**
     * 处理结果（{@code bpm_ru_task.approve_result}）：{@code pass} / {@code return} /
     * {@code reject} / {@code skip} 等；发起节点为空
     *
     * <p>驳回（{@code return}）与拒绝（{@code reject}）在 {@code task_status} 上都是 3，
     * 前端按这个字段区分颜色（驳回黄、拒绝红、通过绿、跳过灰）。
     */
    private String approveResult;

    /**
     * 审批备注（{@code bpm_ru_task.remark}）；发起节点为空
     *
     * <p>与 {@link #variables} 里的 {@code comment} 同源，但**驳回 / 拒绝不走引擎 complete**，
     * 备注只落在 {@code bpm_ru_task.remark} 上、变量快照里没有 {@code comment}
     * （任务没提交过，{@code bpm_ru_task.variables} 还是空的）。
     * 节点信息要显示这类意见只能读这个字段。
     */
    private String remark;
}
