package com.tflow.app.bpm.server.config;

import java.util.Locale;

/**
 * 「申请人与处理人是同一人」时的处理策略。
 *
 * <p>绑定 {@code bpm.approval.same-assignee-policy}，默认 {@link #AUTO_PASS}。
 *
 * <p>只作用于<strong>固定处理人</strong>（任务的 {@code assignee} 有值）：
 * 指定人 / 候选人 / 直接主管这三类分配方式。候选池（候选职务 / 候选职级 / 候选角色）
 * 在认领前不知道是谁，不在这套策略的判定范围内。
 */
public enum SameAssigneePolicy {

    /**
     * 自动通过并留痕 —— 默认。
     *
     * <p>任务一生成就按「通过」处理，审批动作记为 {@code pass}，
     * 备注写「发起人自审，自动通过」，轨迹上也会留下这次处理记录。
     */
    AUTO_PASS,

    /**
     * 允许但标记。
     *
     * <p>照常由发起人本人审批，任务上把 {@code bpm_ru_task.same_as_starter} 置 1，
     * 前端据此显示「本人自审」，用于事后审计。
     */
    MARK,

    /**
     * 禁止自审。
     *
     * <p>发起人本人调用审批接口时直接拒绝（{@code TASK-403}），
     * 只能由他人处理 —— 目前没有转交功能，发起人是唯一处理人时会卡单。
     */
    FORBID,

    /**
     * 不处理。
     *
     * <p>完全维持原始行为：不跳过、不拦截、也不写 {@code same_as_starter} 标记。
     * 相当于把这套机制整体关掉。
     */
    IGNORE;

    /**
     * 宽松解析：兼容 {@code auto_pass} / {@code auto-pass} / {@code AUTOPASS} 等写法，
     * 认不出时回退 {@link #AUTO_PASS}
     */
    public static SameAssigneePolicy of(String value) {
        if (value == null || value.isBlank()) {
            return AUTO_PASS;
        }
        String normalized = value.trim()
                .replace('-', '_')
                .replace(" ", "_")
                .toUpperCase(Locale.ROOT);
        for (SameAssigneePolicy policy : values()) {
            if (policy.name().equals(normalized)) {
                return policy;
            }
        }
        return AUTO_PASS;
    }
}
