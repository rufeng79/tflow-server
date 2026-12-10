package com.tflow.app.auth.server.security.handler;

import com.tflow.app.auth.server.security.mfa.TotpAuthorityNames;
import com.tflow.app.mfa.api.dto.Factor;
import com.tflow.app.mfa.api.dto.FactorType;
import com.tflow.app.mfa.api.feign.MfaFeignClient;
import com.tflow.function.common.security.authentication.UsernameAuthentication;
import com.tflow.function.common.security.entity.AuthUser;
import com.tflow.function.common.struct.Result;
import com.tflow.function.common.utils.ResponseUtils;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.List;

/**
 * 用户名 / 密码登录成功后的处理器（{@code /api/login}）。
 *
 * <p><b>username/password 登录：</b>登录成功后<b>不</b>直接放行，而是立即调
 * {@link MfaFeignClient#listFactors()} 判定当前用户 TOTP 因子绑定状态，把结果以
 * {@link Result#error(String, String, Long)} 形式（HTTP 200）返回给前端：
 * <ul>
 *     <li>有 BOUND TOTP → 返回 {@link TotpAuthorityNames#ERROR_CODE_TOTP_REQUIRED}，
 *         {@code data} 字段携带 {@code factorId}（多 BOUND TOTP 时取 ID 最小的那个），
 *         前端弹 TOTP 输入框并提交到 {@code POST /api/auth-server/oauth2/mfa/totp/verify}
 *         （{@code enroll=false}）</li>
 *     <li>无 BOUND TOTP → 返回 {@link TotpAuthorityNames#ERROR_CODE_TOTP_SETUP_REQUIRED}，
 *         前端引导用户去 {@code POST /api/auth-server/oauth2/mfa/factors/enroll} 完成首次绑定，
 *         拿到 PENDING 因子的 {@code factorId} + {@code otpauthUri} 后再
 *         {@code POST /api/auth-server/oauth2/mfa/totp/verify}（{@code enroll=true}）</li>
 *     <li>Feign 调用失败 → 返回 {@code MFA-TOTP-SETUP-REQUIRED}（保守默认），
 *         让前端引导用户去绑定或重试</li>
 * </ul>
 *
 * <p>注意：login 流程结束后 Spring Security 会自动把 {@code Authentication} 写
 * 到 session（默认 {@code HttpSessionSecurityContextRepository}）。这里返回错误码
 * 时<b>不</b>动 authorities——用户没有真的验证过 TOTP，{@code Authentication.authorities}
 * 里也不应有 {@link TotpAuthorityNames#TOTP_VERIFIED}。这样
 * {@code MfaAuthorizationManager} 在用户接下来访问 {@code /api/auth-server/oauth2/authorize}
 * 时会拒绝；只有当用户走完 MFA 流程（绑 TOTP + verify，或 BOUND TOTP 的二次 verify），
 * {@code MfaTotpVerificationController} 才会把 {@code TOTP_VERIFIED} 写进 session，
 * authorize 端点才会放行。
 *
 * <p><b>非 username/password 登录：</b>邮箱 / 手机 / OAuth2 登录不强制 TOTP
 * （它们的登录本身已含一次性码 / 扫码授权，相当于二次校验），沿用 RequestCache
 * 把 SavedRequest URL 写回 JSON 响应，前端拿到 {@code redirectUrl} 后跳转。
 *
 * <p>为什么在登录成功时做这个判定（而不是每次访问 {@code /api/auth-server/oauth2/authorize}
 * 都在 {@code MfaAuthorizationManager} 里 Feign 调用）：
 * <ul>
 *     <li>登录成功是单点时机，避免对 authorize 端点每次请求都做远程调用
 *         （authorization code 流程有重定向链，单次登录可能触发 2-3 次 authorize）</li>
 *     <li>前端能立刻在登录响应里拿到 MFA 状态，避免静默进入 OAuth2 重定向链后再被拦截</li>
 * </ul>
 */
@Slf4j
@RequiredArgsConstructor
public class LoginAuthenticationSuccessHandler implements AuthenticationSuccessHandler {

    private final JsonMapper jsonMapper;
    private final MfaFeignClient mfaFeignClient;

    private RequestCache requestCache = new HttpSessionRequestCache();
    private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication) throws IOException, ServletException {
        // username/password 登录：检查 TOTP 绑定状态，返回对应错误码
        if (authentication instanceof UsernamePasswordAuthenticationToken upat) {
            AuthUser authUser = (AuthUser) upat.getPrincipal();

            transformAuthentication(request, response, upat, authUser);

            handleTotpStatus(request, response, authUser.getUserId());
            return;
        }

        // 非 username/password 登录（邮箱 / 手机 / OAuth2）：不强制 TOTP，走原有跳转逻辑
        writeRedirectJson(request, response);
    }


    /**
     * 将 UsernamePasswordAuthenticationToken 转为内部的 AuthUserAuthentication
     *
     * @param request
     * @param response
     * @param upat
     * @param authUser
     */
    private void transformAuthentication(HttpServletRequest request, HttpServletResponse response, UsernamePasswordAuthenticationToken upat, AuthUser authUser) {
        // 重建 UsernamePasswordAuthenticationToken，保持原 principal 和 credentials
        UsernameAuthentication newAuth = new UsernameAuthentication(authUser, upat.getAuthorities());

        // 强制写回 session —— 默认 repo 只在 chain 结束时 save，
        // controller 是 chain 中段调用，必须显式 saveContext。
        SecurityContext newCtx = SecurityContextHolder.createEmptyContext();
        newCtx.setAuthentication(newAuth);
        SecurityContextHolder.setContext(newCtx);
        securityContextRepository.saveContext(newCtx, request, response);
    }

    /**
     * username/password 登录成功后，检查 TOTP 绑定状态并返回对应错误码。
     *
     * <p>已绑定 TOTP 时 {@code Result.data} 携带 {@code factorId}，让前端可直接用于
     * {@code POST /api/auth-server/oauth2/mfa/totp/verify}；Feign 调用失败时保守返回
     * SETUP_REQUIRED，让前端引导用户去绑定或重试。
     */
    private void handleTotpStatus(HttpServletRequest request, HttpServletResponse response, Long userId) throws IOException {
        Factor boundTotp;
        try {
            boundTotp = findBoundTotp();
        } catch (Exception e) {
            log.warn("[auth-server] mfa listFactors failed at login userId={}, default to SETUP_REQUIRED",
                    userId, e);
            boundTotp = null;
        }

        String code = boundTotp != null
                ? TotpAuthorityNames.ERROR_CODE_TOTP_REQUIRED
                : TotpAuthorityNames.ERROR_CODE_TOTP_SETUP_REQUIRED;
        String msg = boundTotp != null
                ? "请完成 TOTP 验证"
                : "请先绑定 TOTP 因子";

        // 已绑定 → data= factorId；未绑定 → data= null（@JsonInclude(NON_NULL) 自动省略）
        Long factorId = boundTotp != null ? boundTotp.getId() : null;
        Result<Long> body = Result.<Long>builder()
                .success(false)
                .data(factorId)
                .errorCode(code)
                .errorMessage(msg)
                .build();

        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(jsonMapper.writeValueAsString(body));

        log.info("[auth-server] login response userId={} mfaStatus={} factorId={}",
                userId,
                boundTotp != null ? "TOTP_REQUIRED" : "TOTP_SETUP_REQUIRED",
                factorId);
    }

    /**
     * 沿用 RequestCache 把跳转 URL 写回 JSON（邮箱 / 手机 / OAuth2 登录路径）。
     */
    private void writeRedirectJson(HttpServletRequest request, HttpServletResponse response) throws IOException {
        SavedRequest savedRequest = this.requestCache.getRequest(request, response);
        if (savedRequest == null) {
            Result<String> result = Result.ok("");
            ResponseUtils.writeJson(response, jsonMapper, result);
            return;
        }

        String targetUrl = savedRequest.getRedirectUrl();
        Result<String> result = Result.ok(targetUrl);
        ResponseUtils.writeJson(response, jsonMapper, result);
    }

    /**
     * 调 mfa-server 列当前用户已绑定（{@code status=BOUND}）因子，
     * 返回首个 TOTP 类型因子（无则返回 {@code null}）。
     *
     * <p>多个 BOUND TOTP（理论不允许，构造上 {@code factor_service.listBoundFactors}
     * 默认按 id 升序）时取 ID 最小的那个——保证登录响应的 {@code factorId} 确定。
     */
    private Factor findBoundTotp() {
        Result<List<Factor>> r = mfaFeignClient.listFactors();
        if (r == null || !r.isSuccess() || r.getData() == null) {
            return null;
        }
        return r.getData().stream()
                .filter(f -> f.getFactorType() == FactorType.TOTP)
                .min((a, b) -> Long.compare(
                        a.getId() == null ? Long.MAX_VALUE : a.getId(),
                        b.getId() == null ? Long.MAX_VALUE : b.getId()))
                .orElse(null);
    }
}