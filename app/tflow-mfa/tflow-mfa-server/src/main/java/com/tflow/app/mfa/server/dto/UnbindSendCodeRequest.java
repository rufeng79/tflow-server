package com.tflow.app.mfa.server.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 解绑前发送验证码请求（{@code API.md §14.4}）。
 *
 * <p>若该类型尚未绑定，本端点返回 {@code MFA-FACTOR-NOT-FOUND}。
 */
@Data
public class UnbindSendCodeRequest {

    /** 要解绑的因子类型 */
    @NotNull(message = "{validation.factor.type.notnull}")
    private FactorType type;
}
