package com.tflow.app.mfa.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 校验并激活因子请求（{@code API.md §14.3}）。
 *
 * <p>校验通过后因子从 {@code status=2}（待激活）切换为 {@code status=1}（已绑定）。
 *
 * <p>{@code enroll} 字段对齐 {@code tflow-mfa-client} 的同名字段：auth-server 端
 * {@code /api/auth-server/oauth2/mfa/totp/verify} 通过 {@code MfaFeignClient} 透传本 DTO，
 * mfa-server 端 controller 实现里用 {@code enroll} 决定走 {@code verifyAndActivate}
 * （PENDING→BOUND + sign_count CAS）还是 {@code verifyBoundTotp}（已 BOUND，仅 bump sign_count）。
 * 其他使用本 DTO 的端点（{@code §14.3}、{@code §14.5}、{@code §14.6}）忽略 {@code enroll}。
 */
@Data
public class EnrollVerifyRequest {

    /** §14.2 返回的因子主键 */
    @NotNull(message = "{validation.factor.factorid.notnull}")
    private Long factorId;

    /** 6 位数字动态码 */
    @NotBlank(message = "{validation.factor.code.notblank}")
    @Pattern(regexp = "^\\d{6}$", message = "{validation.factor.code.pattern}")
    private String code;

    /**
     * 是否 enroll 流程。默认 {@code false}；auth-server 端 {@code §15.2} 唯一消费。
     */
    private boolean enroll;
}
