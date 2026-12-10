package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * §13.4 / §13.5 待办任务列表与详情共用结构
 */
@Data
public class TaskItem {

    private String id;

    /**
     * 业务任务 id（{@code bpm_ru_task.id}）
     *
     * <p>查这个任务的附件用它（{@code GET /files?bizType=task&bizIds=}），
     * 和 {@link #id}（Flowable taskId，审批时用）不是一回事。
     */
    private Long bizTaskId;

    private String processInstanceId;
    private Long flowDefinitionId;
    private String flowDefinitionName;
    private String flowKey;
    private String taskName;

    /**
     * 节点定义 key —— 多个当前任务时用逗号拼起来
     */
    private String taskKey;

    /**
     * 当前各任务的处理人 —— 多个当前任务时用逗号拼起来
     */
    private String taskAssignee;

    private Long startBy;
    private String startByName;

    /**
     * 当前处理人 —— 登录名（{@code sys_user.username}）
     *
     * <p>和 {@link #assigneeName} 一样都是登录名；处理人 id 不再冗余在任务表里，
     * 要 id 的话按登录名查用户服务。
     */
    private String assignee;

    private String assigneeName;
    private Date createTime;

    /**
     * 处理人是否就是发起人：0 否 / 1 是
     *
     * <p>前端据此显示「本人自审」。策略为 {@code auto_pass} 时任务会立刻被自动通过，
     * 这一项主要出现在 {@code mark} / {@code forbid} 两种策略下；{@code ignore} 时恒为 0。
     */
    private Integer sameAsStarter;

    /** 流程变量（仅详情接口返回） */
    private Map<String, Object> variables;

    /** 当前审批节点表单 schema JSON（仅详情接口返回） */
    private String formSchema;

    /**
     * 当前任务可执行操作（仅详情接口返回）。
     * 后端按 userTask 节点的 flowable:operations 属性（逗号分隔的 code 集合）展开为 Operation[]；
     * 审批页按此列表渲染右上角按钮，点击时把 code 作为 action 传给 13.6。
     * 节点未配置 flowable:operations 时为空数组。
     */
    private List<Operation> operations;

    /** 历史节点信息（仅详情接口返回） */
    private List<NodeHistoryItem> nodeHistories;
}