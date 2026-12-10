package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;

/**
 * §13.14 流程图上的一个 activity 状态
 *
 * <p>数据来自 {@code bpm_ru_activity} —— 流程实例的**全部** activity：
 * startEvent / endEvent / userTask / serviceTask / exclusiveGateway / parallelGateway /
 * 子流程容器都在里面（由引擎事件 {@code ACTIVITY_STARTED} 驱动落库）；
 * 前端按 {@link #actId} 对上 bpmn-js 图形里的元素，再按 {@link #status} 上色。
 *
 * <p>同一个 {@code actId} 可能有多行：会签（每人一行）、驳回后重走（{@code visit_no} 递增）。
 */
@Data
public class ProcessActivityData {

    /**
     * BPMN 元素 id（= Flowable activityId，userTask 上就是 taskDefinitionKey）
     *
     * <p>对应 bpmn-js 的 {@code element.businessObject.id}，状态映射就按它。
     * 与 {@link #activityId} 同值（两个字段都留着，方便前端按习惯取名）。
     */
    private String actId;

    /**
     * 元素 id —— 与 {@link #actId} 相同
     *
     * <p>{@code bpm_ru_activity.activity_id}：节点是 BPMN 元素 id，连线是 sequenceFlow 的 id。
     */
    private String activityId;

    /**
     * BPMN 元素类型：{@code startEvent} / {@code userTask} / {@code serviceTask} /
     * {@code exclusiveGateway} / {@code endEvent} ……
     *
     * <p>取自 Flowable 事件的 activityType，与 bpmn-js 的 {@code $type} 去掉 {@code bpmn:} 前缀后一致。
     */
    private String actType;

    /** 元素名称；XML 没写 name 时等于 {@link #actId} */
    private String actName;

    /**
     * 处理动作：{@code pass} / {@code reject} / {@code return} / {@code skip}
     *
     * <p>只有 userTask 有。{@code skip} 是「没匹配到处理人，节点被自动跳过」——
     * 老数据（本次升级前跳过的）{@code status} 还是 1，前端按这个字段兼容识别。
     */
    private String action;

    /**
     * 处理人登录名
     *
     * <p>只有 userTask 有 —— 候选池任务还没人认领时为空；开始事件返回发起人。
     */
    private String assignee;

    /** 进入节点时间 */
    private Date startTime;

    /** 离开节点时间；还在跑（{@link #status} = 0）时为空 */
    private Date endTime;

    /**
     * 节点状态：0 进行中 / 1 已完成 / 2 已取消（流程终止、撤回时的残留节点）/ 3 跳过 /
     * 4 已拒绝（处理人点了「拒绝」，整单结束）
     *
     * <p>3 = 没有匹配到处理人、被自动跳过。前端把跳过的节点和它两端的连线画成虚线
     * （{@link #action} 也是 {@code skip}）。
     *
     * <p>4 = 拒绝节点，前端单独画红色。由后端按 {@code bpm_ru_task} 的最终结果纠正得出，
     * 不落 {@code bpm_ru_activity}（库里那一行被流程终止事件写成了「已取消」）。
     * 「驳回」退回的节点不算，它之后还会重走，仍按已完成返回。
     */
    private Integer status;
}
