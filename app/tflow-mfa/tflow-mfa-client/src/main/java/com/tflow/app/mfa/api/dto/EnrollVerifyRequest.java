package com.tflow.app.mfa.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * MFA 因子激活 / 二次验证请求 DTO。
 *
 * <p>复刻自 {@code app/tflow-mfa/.../dto/EnrollVerifyRequest}，避免
 * {@code tflow-mfa-client} 反向依赖 {@code tflow-mfa}。
 *
 * <p>{@code code} 字段固定为 6 位数字 — 同时兼容 TOTP（RFC 6238 输出）
 * 与 EMAIL/PHONE（mock 或 enrollmentCodeStore 中的 6 位码）。
 *
 * <p>{@code enroll} 字段标识此次 verify 调用是否为 enroll 流程（auth-server 端
 * {@code /api/auth-server/oauth2/mfa/totp/verify} 唯一使用）：
 * <ul>
 *     <li>{@code enroll=true} — 用户刚走完 {@code POST /api/mfa-server/factors/enroll}
 *         拿到 PENDING 因子，调本端点时直接走 {@code verifyAndActivate}（PENDING → BOUND +
 *         sign_count CAS），等价于把 {@code §14.3 /api/mfa-server/factors/enroll/verify}
 *         和写入 {@code TOTP_VERIFIED} session 两步合一</li>
 *     <li>{@code enroll=false}（默认）— 用户已绑定（{@code status=BOUND}）的二次
 *         校验，走 {@code verifyBoundTotp}（不动 status，仅 bump sign_count）</li>
 * </ul>
 *
 * <p>其他使用 {@link EnrollVerifyRequest} 的端点（{@code §14.3}、{@code §14.5}、
 * {@code §14.6}）忽略 {@code enroll} 字段。
 */
@Data
public class EnrollVerifyRequest {

    /** 因子主键（来自 enroll 响应或 listFactors） */
    @NotNull
    private Long factorId;

    /** 用户提交的 6 位动态码 */
    @NotBlank
    @Pattern(regexp = "^\\d{6}$", message = "{validation.code.digits}")
    private String code;

    /**
     * 是否 enroll 流程 — auth-server 端 {@code /api/auth-server/oauth2/mfa/totp/verify} 用来区分
     * 走 {@code verifyAndActivate}（PENDING→BOUND）还是 {@code verifyBoundTotp}
     * （已 BOUND，仅 bump sign_count）。默认 {@code false}，保留向后兼容。
     */
    private boolean enroll;
}