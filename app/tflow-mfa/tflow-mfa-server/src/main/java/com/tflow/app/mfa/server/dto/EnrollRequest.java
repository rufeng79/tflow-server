package com.tflow.app.mfa.server.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 发起绑定 MFA 因子请求（{@code API.md §14.2}）。
 *
 * <p>{@code type} 决定后端 challenge 形式：TOTP 返回 {@code secret} + {@code otpauthUri}；
 * EMAIL / PHONE 投递 6 位验证码（mock 环境下随响应一并返回 {@code devCode}）。
 * <br>{@code target} 仅 EMAIL / PHONE 有效：目标邮箱或手机号；不传则使用当前用户的默认邮箱 / 手机号。
 */
@Data
public class EnrollRequest {

    /**
     * 要绑定的用户 ID。
     *
     * <p>由调用方（auth-server 的 {@code MfaTotpVerificationController#enrollFactor}）
     * 显式传入。{@code POST /internal/mfa/factors/enroll} 已配置为 {@code permitAll}，
     * mfa-server 端不依赖 {@code SecurityContextHolder}，直接从入参读取。
     */
    @NotNull(message = "{validation.factor.userid.notnull}")
    private Long userId;

    /** 要绑定的因子类型 */
    @NotNull(message = "{validation.factor.type.notnull}")
    private FactorType type;

    /** 目标邮箱 / 手机号（仅 EMAIL / PHONE 有效） */
    @Size(max = 255, message = "{validation.factor.target.size}")
    private String target;
}
