package com.tflow.app.mfa.api.dto;

/**
 * MFA 因子类型。
 *
 * <p>与 {@code app/tflow-mfa/.../dto/FactorType} 字段一一对应。
 * 复刻而非直接依赖，避免 {@code tflow-mfa-client} 反向依赖 {@code tflow-mfa}
 * （mfa-client 是 contract 模块，auth-server 通过它访问 mfa-server）。
 */
public enum FactorType {

    /** 基于时间的一次性密码（Google / 微软 Authenticator） */
    TOTP,

    /** 邮箱验证码 */
    EMAIL,

    /** 短信验证码 */
    PHONE
}