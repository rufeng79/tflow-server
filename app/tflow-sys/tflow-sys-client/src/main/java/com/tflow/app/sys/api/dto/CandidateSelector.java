package com.tflow.app.sys.api.dto;

import lombok.Data;

/**
 * 一条候选条件 —— BPM 把任务上的候选池原样带过来，由 sys 解析成具体的人。
 *
 * <p>字段与 {@code bpm_task_candidate} 一一对应：
 * <ul>
 *   <li>{@code type} —— 1 用户 / 3 职务 / 4 职级</li>
 *   <li>{@code orgType} —— 组织范围：company / subsidiary / topDept / dept</li>
 *   <li>{@code orgId} —— 候选编码里拼的那个组织 id，解析时按「这个职务在该组织范围内有没有岗位」判断</li>
 *   <li>{@code value} —— 用户是登录名，职务是 id，职级是等级值</li>
 * </ul>
 */
@Data
public class CandidateSelector {

    /** 候选类型：用户 */
    public static final int TYPE_USER = 1;

    /** 候选类型：职务 */
    public static final int TYPE_POSITION = 3;

    /** 候选类型：职级 */
    public static final int TYPE_LEVEL = 4;

    /** 候选类型：1 用户 / 3 职务 / 4 职级 */
    private Integer type;

    /** 组织范围类型：company / subsidiary / topDept / dept（用户候选为空） */
    private String orgType;

    /** 组织范围 id —— 为 {@code null} 时这条候选匹配不到任何人 */
    private Long orgId;

    /** 候选值：用户 = 登录名，职务 = id，职级 = 等级值 */
    private String value;
}
