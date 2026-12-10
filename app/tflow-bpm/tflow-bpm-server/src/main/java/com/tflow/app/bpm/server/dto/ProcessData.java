package com.tflow.app.bpm.server.dto;

import lombok.Data;

/**
 * §13.12 流程实例基本信息（详情页抬头）
 */
@Data
public class ProcessData {

    /** 流程实例 id，带 {@code PROC-} 前缀 */
    private String processInstanceId;

    /** 流程名称（{@code bpm_flow_definition.name}） */
    private String processName;

    /** 发起时使用的版本号，如 1 */
    private Integer processVersion;

    /** 发起人用户 id */
    private Long startBy;

    /** 发起人登录名（{@code sys_user.username}） */
    private String startByName;
}
