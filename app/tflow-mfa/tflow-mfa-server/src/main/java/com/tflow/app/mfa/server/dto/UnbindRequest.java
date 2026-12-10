package com.tflow.app.mfa.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 校验验证码并解绑请求（{@code API.md §14.5}）。
 *
 * <p>注意：与 §14.4 的 {@code type} 字段不同，本端点使用 {@code factorType}。
 * 校验通过后物理删除该类型 {@code status=1} 的因子记录。
 */
@Data
public class UnbindRequest {

    /** 要解绑的因子类型 */
    @NotNull(message = "{validation.factor.factortype.notnull}")
    private FactorType factorType;

    /** 6 位数字动态码 */
    @NotBlank(message = "{validation.factor.code.notblank}")
    @Pattern(regexp = "^\\d{6}$", message = "{validation.factor.code.pattern}")
    private String code;
}
