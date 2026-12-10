package com.tflow.app.bpm.server.dto;

import lombok.Data;

/**
 * §13.11 实例当前待办节点
 */
@Data
public class InstanceTaskState {

    /** BPMN userTask id（用于在流程图上标出该节点） */
    private String taskKey;

    /** BPMN userTask name */
    private String taskName;

    /** 处理人用户名；待认领（无人认领）时为空 */
    private String assignee;

    /** 处理人用户名 */
    private String assigneeName;
}
