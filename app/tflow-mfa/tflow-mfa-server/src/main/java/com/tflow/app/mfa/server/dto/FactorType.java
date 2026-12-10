package com.tflow.app.mfa.server.dto;

/**
 * MFA 因子类型（{@code API.md §14}）。
 *
 * <p>前端硬编码三种类型；后端按 {@code type} 字段分派 enroll 与 verify 流程：
 * <ul>
 *     <li>{@link #TOTP} — 基于时间的一次性密码（Google / 微软 Authenticator）</li>
 *     <li>{@link #EMAIL} — 邮箱验证码</li>
 *     <li>{@link #PHONE} — 短信验证码</li>
 * </ul>
 */
public enum FactorType {

    TOTP,
    EMAIL,
    PHONE
}
