package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * §13.12 当前待办任务（详情页右侧审批区）
 */
@Data
public class ProcessCurrentTask {

    /** 任务 id，带 {@code TASK-} 前缀 */
    private String taskId;

    /**
     * 处理人登录名（{@code sys_user.username}）
     *
     * <p>前端拿它跟当前登录用户比对，判断「能不能审批」。
     * 候选池模式（还没人认领）时为空，此时要结合候选判断。
     */
    private String taskAssignee;

    /**
     * 任务 owner（登录名）
     *
     * <p>代办时 Flowable 把原处理人留在 owner 上、assignee 换成被委派人；
     * 被委派人办完（resolve）后 assignee 再回到 owner。
     */
    private String taskOwner;

    /**
     * 是否处于「代办中」（任务被委派、还没交回）
     *
     * <p>前端据此提示「代办中」，并且此时只给一个「办理完成（交回）」按钮。
     */
    private Boolean delegated;

    /** 当前节点表单 schema（JSON 字符串，原样返回） */
    private String formSchema;

    /** 当前节点可执行的操作，审批页按此渲染按钮 */
    private List<Operation> operations = new ArrayList<>();
}
