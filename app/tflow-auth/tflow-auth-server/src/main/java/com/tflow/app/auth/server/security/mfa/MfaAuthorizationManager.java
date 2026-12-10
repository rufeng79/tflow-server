package com.tflow.app.auth.server.security.mfa;

import com.tflow.function.common.security.authentication.UsernameAuthentication;
import com.tflow.function.common.security.entity.AuthUser;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.AuthenticatedAuthorizationManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

import java.util.function.Supplier;

/**
 * 在 {@code /api/auth-server/oauth2/authorize} 端点强制 username/password 登录的用户
 * 已完成 TOTP 校验的 {@link AuthorizationManager}。
 *
 * <p><b>判定逻辑：</b>
 * <ol>
 *     <li>{@code Authentication} 为 null 或未认证 → 返回 {@code false}
 *         （让 {@code .anyRequest().authenticated()} 重定向到登录页）</li>
 *     <li>principal 不是 {@link AuthUser}（兜底） → 放行</li>
 *     <li>{@code Authentication} 不是 {@link UsernamePasswordAuthenticationToken}
 *         （邮箱 / 手机 / OAuth2 登录） → 放行，本任务只强制 password 登录</li>
 *     <li>已带 {@link TotpAuthorityNames#TOTP_VERIFIED} authority → 放行</li>
 *     <li>否则拒绝 → 触发 {@code MfaAccessDeniedHandler} 返回
 *         {@code MFA-TOTP-SETUP-REQUIRED}（引导前端引导用户去绑定）</li>
 * </ol>
 *
 * <p><b>TOTP 状态判定职责已下沉：</b>具体的 TOTP 因子绑定情况查询
 * （{@code mfaFeignClient.listFactors()}）由
 * {@link com.tflow.security.authorization.server.security.LoginAuthenticationSuccessHandler}
 * 在登录成功时执行，把结果以 {@link TotpAuthorityNames#TOTP_VERIFIED} authority
 * 形式固化到 {@code Authentication.authorities}。本类只读 authority，不再做远程调用。
 *
 * <p>这样设计的好处：
 * <ul>
 *     <li>authorize 端点的鉴权是本地内存读，零网络开销</li>
 *     <li>避免每次 authorize 重定向都做一次 mfa-server 调用</li>
 *     <li>判定逻辑集中到登录成功时点（一次性事件），后续 authorize 流程只需读已固化的标记</li>
 * </ul>
 */
@Slf4j
public class MfaAuthorizationManager implements AuthorizationManager<RequestAuthorizationContext> {

    private final AuthenticatedAuthorizationManager<RequestAuthorizationContext> authenticatedManager =
            AuthenticatedAuthorizationManager.authenticated();

    @Override
    public @Nullable AuthorizationResult authorize(
            Supplier<? extends @Nullable Authentication> authentication,
            RequestAuthorizationContext object) {

        Authentication auth = authentication.get();

        if (!authenticatedManager.authorize(authentication, object).isGranted()) {
            // 未登录：拒绝，让 .anyRequest().authenticated() 把请求重定向到登录页
            return new AuthorizationDecision(false);
        }

        if (!(auth.getPrincipal() instanceof AuthUser)) {
            // 兜底：理论上 password 登录的 principal 一定是 AuthUser
            // 如果不是（如 test bypass），放行
            log.warn("[auth-server] mfa check skipped: principal is not AuthUser ({}).",
                    auth.getPrincipal() == null ? "null" : auth.getPrincipal().getClass().getName());
            return new AuthorizationDecision(true);
        }

        // 邮箱 / 手机 / OAuth2 登录的 custom Authentication 不强制 TOTP
        // （它们的登录本身已含一次性码 / 扫码授权，相当于二次校验）
        if (!(auth instanceof UsernameAuthentication)) {
            return new AuthorizationDecision(true);
        }

        // TOTP 校验状态由 LoginAuthenticationSuccessHandler 在登录成功时写入；
        // 这里只读 authority，不再做远程调用。
        boolean totpVerified = auth.getAuthorities().stream()
                .anyMatch(a -> TotpAuthorityNames.TOTP_VERIFIED.equals(a.getAuthority()));
        if (totpVerified) {
            return new AuthorizationDecision(true);
        }

        // 未带 TOTP_VERIFIED：用户在登录时未绑定 TOTP（LoginAuthHandler 已判定），
        // 拒绝让 MfaAccessDeniedHandler 返回 SETUP_REQUIRED 引导用户去绑定。
        return new AuthorizationDecision(false);
    }
}