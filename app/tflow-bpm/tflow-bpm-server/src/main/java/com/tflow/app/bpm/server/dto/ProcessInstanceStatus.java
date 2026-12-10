package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * §13.11 流程实例当前状态
 *
 * <p>「我的任务」页点「查看」时用：{@code flowVersionId} 用来拉 BPMN XML 渲染流程图，
 * {@code currentTasks[].taskKey} 用来在图上标出当前所在节点，
 * {@code completedNodeIds} 用来标出已经走过的节点。
 */
@Data
public class ProcessInstanceStatus {

    /** 流程实例 id */
    private String processInstanceId;

    /** 所属流程定义 id */
    private Long flowDefinitionId;

    /** 渲染流程图用的版本 id（调 11.10 拉该版本的 BPMN XML） */
    private Long flowVersionId;

    /** running / completed / rejected */
    private String status;

    /** 当前待办节点；并行网关时可能多个，流程已结束时为空数组 */
    private List<InstanceTaskState> currentTasks = new ArrayList<>();

    /** 已经走过的节点 id（BPMN element id，含开始事件） */
    private List<String> completedNodeIds = new ArrayList<>();
}
