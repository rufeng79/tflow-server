package com.tflow.app.bpm.server.dto;

import lombok.Data;

/**
 * §13.10 认领任务（签收）的结果
 */
@Data
public class ClaimResult {

    /** 被签收的任务 id（{@code TASK-} 前缀风格） */
    private String taskId;

    /** 所属流程实例 id */
    private String processInstanceId;

    /** 签收后的处理人用户名 */
    private String assignee;

    /** 签收后的处理人用户名 */
    private String assigneeName;
}
