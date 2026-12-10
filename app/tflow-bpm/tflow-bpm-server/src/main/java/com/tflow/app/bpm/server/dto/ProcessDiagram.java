package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * §13.14 流程图渲染数据：BPMN XML + 各节点当前状态
 *
 * <p>前端拿 {@link #processData} 里的 {@code bpmnXml} 画图，
 * 再按 {@link #activityData} 给节点上色 / 标处理人（{@code actId} 对上 bpmn-js 的元素 id）。
 *
 * <p>全部读业务表（{@code bpm_ru_flow_instance} / {@code bpm_flow_definition} /
 * {@code bpm_flow_version} / {@code bpm_ru_task}），不查 Flowable。
 */
@Data
public class ProcessDiagram {

    /** 流程实例 id，带 {@code PROC-} 前缀 */
    private String processInstanceId;

    /** Flowable 流程定义 id（{@code ACT_RE_PROCDEF.ID_}，如 {@code leave_request:3:xxx}） */
    private String processId;

    /** 流程定义 key（业务侧 flowKey，如 {@code leave_request}） */
    private String processDefKey;

    /** 流程名称（{@code bpm_flow_definition.name}） */
    private String processName;

    /** 发起时使用的版本号，如 1 */
    private Integer processVersion;

    /** 发起人用户 id */
    private Long startBy;

    /** 发起人登录名 */
    private String startByName;

    /** 图形数据：就是该实例所用版本的 BPMN XML */
    private ProcessDiagramData processData;

    /**
     * 节点状态：实例的全部 activity（读 {@code bpm_ru_activity}），按进入时间正序
     *
     * <p>事件 / 网关 / 服务任务 / 用户任务都在里面；同一节点会签或重走时会有多行。
     */
    private List<ProcessActivityData> activityData = new ArrayList<>();
}
