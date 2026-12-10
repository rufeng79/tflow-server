package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Map;

/**
 * §13.6 审批结果响应
 */
@Data
public class ApprovalResult {

    private String taskId;
    private String processInstanceId;
    private String action;
    private Boolean finished;
    private String nextTaskKey;
    private Map<String, Object> variables;
}