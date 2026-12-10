package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;

/**
 * §13.9 流程查询列表项（一行 = 一个流程实例）
 *
 * <p>来源是 {@code bpm_ru_flow_instance}（实例镜像表），
 * {@code currentAssignee*} / {@code currentTaskName} 由该实例上还开着的
 * {@code bpm_ru_task} 聚合而成；{@code completed} / {@code rejected} 实例这几个字段为空。
 */
@Data
public class ProcessInstanceItem {

    /** 实例 id，带 {@code PROC-} 前缀 */
    private String id;

    private Long flowDefinitionId;

    private Long flowVersionId;

    private String flowKey;

    private String flowDefinitionName;

    /** 发起人 id */
    private Long startBy;

    /** 发起人登录名 */
    private String startByName;

    private Date startTime;

    /** 流程结束时间（仅 completed / rejected 有值） */
    private Date endTime;

    /** running / completed / rejected */
    private String status;

    /** 当前处理人（登录名，多个用逗号拼接；仅 running 有值） */
    private String currentAssigneeName;

    /** 当前节点名称（多个用逗号拼接；仅 running 有值） */
    private String currentTaskName;
}
