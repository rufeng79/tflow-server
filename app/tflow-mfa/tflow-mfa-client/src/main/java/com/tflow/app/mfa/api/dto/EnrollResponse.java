package com.tflow.app.mfa.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/**
 * 发起绑定 MFA 因子响应 — {@code tflow-mfa-client} 精简版。
 *
 * <p>复刻自 {@code app/tflow-mfa/.../dto/EnrollResponse}（字段名一致），避免
 * {@code tflow-mfa-client} 反向依赖 {@code tflow-mfa}。
 *
 * <p>TOTP 携带 {@link #secret} + {@link #otpauthUri}（用于 Google Authenticator
 * 等 App 扫码）；EMAIL / PHONE 在 mock 环境携带 {@link #devCode}（生产环境由
 * 邮件 / 短信网关投递，前端不会拿到）。
 *
 * <p>{@code @JsonInclude(NON_NULL)} 自动省略无关字段——例如 TOTP 不发码则
 * {@link #devCode} 不出现；EMAIL / PHONE 没有 secret/otpauthUri 也不会出现。
 *
 * <p>使用方：auth-server {@code MfaTotpVerificationController#enroll}
 * （{@code POST /api/auth-server/oauth2/mfa/factors/enroll}）拿到响应后透传给前端。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class EnrollResponse {

    /** 本次 enroll 生成的因子主键（{@code status=PENDING}）— 传给 §15.2 verify 端点 */
    private Long factorId;

    /** 与请求 {@code type} 一致 */
    private FactorType factorType;

    /** 因子目标：TOTP 为 {@code Authenticator}；EMAIL / PHONE 为发码目标 */
    private String target;

    /** 仅 TOTP：Base32 编码的 16 位密钥 */
    private String secret;

    /** 仅 TOTP：形如 {@code otpauth://totp/...}，前端用其渲染二维码 */
    private String otpauthUri;

    /** 仅 mock 环境 EMAIL / PHONE：当前发往 {@code target} 的 6 位验证码，用于演示 */
    private String devCode;
}