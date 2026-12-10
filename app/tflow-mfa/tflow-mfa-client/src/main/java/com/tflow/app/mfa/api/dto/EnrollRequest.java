package com.tflow.app.mfa.api.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 发起绑定 MFA 因子请求 — {@code tflow-mfa-client} 精简版。
 *
 * <p>复刻自 {@code app/tflow-mfa/.../dto/EnrollRequest}（字段名一致），避免
 * {@code tflow-mfa-client} 反向依赖 {@code tflow-mfa}。
 *
 * <p>{@code type} 决定后端 challenge 形式：TOTP 返回 {@code secret} +
 * {@code otpauthUri}；EMAIL / PHONE 投递 6 位验证码（mock 环境下随响应一并返回
 * {@link EnrollResponse#getDevCode()}）。
 * <br>{@code target} 仅 EMAIL / PHONE 有效：目标邮箱或手机号；不传则使用当前
 * 用户的默认邮箱 / 手机号（由 mfa-server 端解析）。
 *
 * <p>使用方：auth-server {@code MfaTotpVerificationController#enroll}
 * （{@code POST /api/auth-server/oauth2/mfa/factors/enroll}）透传给 mfa-server 内部的
 * {@code SysMfaFactorService.enroll(userId, request)}。
 */
@Data
public class EnrollRequest {
    /** 要绑定的因子类型（{@code TOTP / EMAIL / PHONE}） */
    @NotNull
    private FactorType type;

    /** 目标邮箱 / 手机号（仅 EMAIL / PHONE 有效；TOTP 可不传） */
    @Size(max = 255)
    private String target;
}