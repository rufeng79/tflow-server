package com.tflow.app.mfa.server.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/**
 * 发起绑定 MFA 因子响应（{@code API.md §14.2}）。
 *
 * <p>TOTP 携带 {@code secret} + {@code otpauthUri}；EMAIL / PHONE 在 mock 环境携带 {@code devCode}。
 * 无关字段为 {@code null}（{@code @JsonInclude(NON_NULL)} 自动省略）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class EnrollResponse {

    /** 本次 enroll 生成的因子主键，传给 §14.3 作为入参 */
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
