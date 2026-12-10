package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * §13.12 流程实例详情（流程详情页一次拿全）
 *
 * <p>内容各管一段：
 * <ul>
 *   <li>{@link #processInstanceStatus} —— 实例状态，决定详情页要不要显示审批 / 撤回</li>
 *   <li>{@link #processData} —— 流程抬头：实例 id、流程名、版本、发起人</li>
 *   <li>{@link #formData} —— 时间线上每个节点的表单：发起节点的表单 + 各审批节点的表单与提交值</li>
 *   <li>{@link #currentTask} —— 当前待办：并行 / 会签时多个，前端按 {@code taskAssignee}
 *       判断当前登录用户能不能审批</li>
 * </ul>
 */
@Data
public class ProcessInstanceDetail {

    /** 流程基本信息 */
    private ProcessData processData;

    /**
     * 流程实例状态：{@code running} / {@code completed} / {@code rejected}
     *
     * <p>与 §13.11 的 {@code status} 取值一致 —— 详情页要按状态决定是否显示
     * 「审批」「撤回」按钮，不必再多调一次状态接口。
     */
    private String processInstanceStatus;

    /** 节点表单数据：发起节点在前，已处理的审批节点按时间正序 */
    private List<ProcessFormData> formData = new ArrayList<>();

    /** 当前待办任务；流程已结束时为空数组 */
    private List<ProcessCurrentTask> currentTask = new ArrayList<>();

    /**
     * 附件总数：发起 + 各审批节点上传的，不含表单 Upload 字段里的附件
     *
     * <p>前端「附件」页签一进详情页就要显示这个数字（页面首屏只调 detail），
     * 所以由实例上的计数列直接返回，不在这里现算附件列表。
     */
    private Integer attachmentCount = 0;
}
