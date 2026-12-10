package com.tflow.app.mfa.server.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/**
 * 解绑前发送验证码响应（{@code API.md §14.4}）。
 *
 * <p>TOTP 不真发码（{@code devCode} 为 null），EMAIL / PHONE 在 mock 环境下返回 {@code devCode}。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class UnbindSendCodeResponse {

    /** 与请求 {@code type} 一致 */
    private FactorType factorType;

    /** 验证码投递目标：TOTP 为 {@code Authenticator} 或因子自身 {@code target}；EMAIL / PHONE 为邮箱 / 手机号 */
    private String sentTo;

    /** 仅 mock 环境 EMAIL / PHONE：当前发往 {@code sentTo} 的 6 位验证码，用于演示 */
    private String devCode;
}
