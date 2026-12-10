package com.tflow.app.auth.server.security.mfa;

/**
 * TOTP 相关的常量定义。
 *
 * <p>集中放 authority 名称和错误码，避免散落在多个类里产生 typo 或不一致。
 */
public final class TotpAuthorityNames {

    /**
     * TOTP 校验已通过 — 由 {@code LoginAuthenticationSuccessHandler} 在登录成功时
     * （检查到当前用户已绑定 TOTP 因子）或 {@code MfaTotpVerificationController}
     * 在二次验证成功后写入 {@code Authentication.authorities}。
     *
     * <p>{@code MfaAuthorizationManager} 在 {@code /api/auth-server/oauth2/authorize}
     * 读到该 authority 即直接放行。
     */
    public static final String TOTP_VERIFIED = "TOTP_VERIFIED";

    /** 错误码：已绑定 TOTP 但当前会话未完成验证 — 前端应展示 TOTP 输入框 */
    public static final String ERROR_CODE_TOTP_REQUIRED = "MFA-TOTP-REQUIRED";

    /** 错误码：未绑定 TOTP — 前端应引导用户去绑定 */
    public static final String ERROR_CODE_TOTP_SETUP_REQUIRED = "MFA-TOTP-SETUP-REQUIRED";

    /** 错误码：verify 端点的通用失败 */
    public static final String ERROR_CODE_TOTP_VERIFY_FAILED = "MFA-TOTP-VERIFY-FAILED";

    private TotpAuthorityNames() {
    }
}