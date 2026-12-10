package com.tflow.app.auth.server.controller;

import com.tflow.app.mfa.api.dto.EnrollRequest;
import com.tflow.app.mfa.api.dto.EnrollResponse;
import com.tflow.app.mfa.api.dto.EnrollVerifyRequest;
import com.tflow.app.mfa.api.dto.Factor;
import com.tflow.app.mfa.api.feign.MfaFeignClient;
import com.tflow.app.auth.server.security.mfa.TotpAuthorityNames;
import com.tflow.function.common.security.authentication.UsernameAuthentication;
import com.tflow.function.common.security.entity.AuthUser;
import com.tflow.function.common.struct.Result;
import com.tflow.web.exception.BizException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/**
 * MFA 因子绑定 / 验证代理入口 — 处于 {@code /api/auth-server/oauth2/authorize} 被
 * {@code MfaAuthorizationManager} 拒绝后的引导流程。
 *
 * <p><b>三个端点：</b>
 * <ol>
 *     <li>{@code POST /factors/enroll}（enroll 代理）— 未绑定 TOTP 的用户
 *         收到 {@code MFA-TOTP-SETUP-REQUIRED} 后，前端走本端点发起绑定；
 *         透传到 mfa-server 内部的 {@code SysMfaInternalController#enroll}，
 *         返回 PENDING 因子的 {@code factorId} + {@code otpauthUri}（TOTP）/
 *         {@code devCode}（EMAIL/PHONE mock）。</li>
 *     <li>{@code POST /totp/verify}（TOTP 验证合一）— 用户提交 6 位码；
 *         根据 {@link EnrollVerifyRequest#isEnroll()} 区分：
 *         <ul>
 *             <li>{@code enroll=true} — 走 {@link MfaFeignClient#verifyAndActivate}，
 *                 mfa-server 把因子从 {@code PENDING} 切到 {@code BOUND} + 写入
 *                 {@code sign_count}</li>
 *             <li>{@code enroll=false} — 走 {@link MfaFeignClient#verifyBoundTotp}，
 *                 已绑定 TOTP 的二次校验，仅 bump {@code sign_count}</li>
 *         </ul>
 *         成功后把 {@link TotpAuthorityNames#TOTP_VERIFIED} 写到 session + 用
 *         {@link RequestCache} 取 {@link SavedRequest} 把跳转 URL 作为 {@code data}
 *         返回给前端（与 {@code LoginAuthenticationSuccessHandler#writeRedirectJson}
 *         行为一致）</li>
 * </ol>
 *
 * <p>{@code /factors/enroll} <b>不</b>写 authorities——PENDING 因子还未真正校验
 * 过码，不算 verify 通过。
 *
 * <p><b>verify 流程：</b>
 * <ol>
 *     <li>读当前 {@code SecurityContextHolder} 的 {@code Authentication}
 *         （必须已 username/password 登录，principal 是 {@link AuthUser}）</li>
 *     <li>根据 {@code enroll} 标志调 {@link MfaFeignClient#verifyAndActivate} 或
 *         {@link MfaFeignClient#verifyBoundTotp}，mfa-server 内部走真实 RFC 6238 +
 *         {@code sign_count} 反重放 CAS</li>
 *     <li>成功后在 {@code Authentication.authorities} 加
 *         {@link TotpAuthorityNames#TOTP_VERIFIED}，重建 {@code UsernamePasswordAuthenticationToken}</li>
 *     <li>{@code SecurityContextHolder.setContext(newCtx)} +
 *         {@code securityContextRepository.saveContext(newCtx, req, resp)}
 *         强制持久化到 HTTP session</li>
 *     <li>用 {@link RequestCache} 取 {@link SavedRequest}（用户登录前 Spring Security
 *         缓存的目标 URL，如 {@code /api/auth-server/oauth2/authorize?...}），作为
 *         {@code data} 返回给前端，前端拿到 URL 后跳转走 OAuth2 authorize 流程</li>
 * </ol>
 *
 * <p>持久化是关键：默认 {@code HttpSessionSecurityContextRepository} 只在
 * {@code SecurityContextHolderFilter} 链结束时才 save；本 controller 是 chain
 * 中段调用，必须显式 {@code saveContext} 才能让下一次
 * {@code /api/auth-server/oauth2/authorize} 请求从 session 重新 load 时拿到新 authorities。
 *
 * <p>路径前缀 {@code /api/auth-server/oauth2/mfa} 与 {@code /api/auth-server/oauth2/authorize} 同
 * 一 namespace，但本端点由独立的 {@code mfaVerifySecurityFilterChain}
 * （{@code Order(BASIC_AUTH_ORDER-3)}）匹配，鉴权规则仅
 * {@code .anyRequest().authenticated()}，不经过 {@code MfaAuthorizationManager}
 * 避免循环拦截。
 */
@Slf4j
@RestController
@RequestMapping("/api/auth-server/oauth2/mfa")
@RequiredArgsConstructor
public class MfaTotpVerificationController {

    private final MfaFeignClient mfaFeignClient;

    /**
     * 默认与 auth-server {@code loginSecurityFilterChain} 一致 ——
     * session 仓储。{@code mfaVerifySecurityFilterChain} 没有显式设
     * {@code .securityContext(...)}，所以走 Spring Security 6.x 默认
     * {@code HttpSessionSecurityContextRepository}。
     */
    private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

    /**
     * SavedRequest 仓储 — 与 {@code LoginAuthenticationSuccessHandler}
     * 使用同一份 {@link HttpSessionRequestCache}，保证 verify 流程能拿到用户
     * 登录前 Spring Security 缓存的目标 URL（典型场景：
     * 用户访问 {@code /api/auth-server/oauth2/authorize?...} → 未登录被重定向 →
     * username/password 登录 → TOTP 拦截 → verify 通过后回到 authorize）。
     */
    private final RequestCache requestCache = new HttpSessionRequestCache();

    /**
     * §15.2 enroll 代理 — 透传到 mfa-server 的 {@code POST /internal/mfa/factors/enroll}。
     *
     * <p>前端在收到登录响应 {@code MFA-TOTP-SETUP-REQUIRED} 后调用本端点，
     * 拿到 PENDING 因子的 {@code factorId}（传给 {@code /totp/verify}）+
     * TOTP {@code otpauthUri}（用于 Google Authenticator 渲染二维码）/
     * EMAIL/PHONE mock {@code devCode}。
     *
     * <p>本端点<b>不</b>写 {@code TOTP_VERIFIED} authority——enroll 只是拿到
     * 待激活因子，并未真正校验码；TOTP 校验在用户拿到码后调 {@code /totp/verify}
     * （{@code enroll=true}）才完成。
     *
     * <p>mfa-server 端通过 {@link MfaFeignClient} 自动透传上游 JWT，
     * 不需要前端单独带 token；同 {@code loginSecurityFilterChain} 的鉴权上下文。
     *
     * @param request {@code type}（{@code TOTP} / {@code EMAIL} / {@code PHONE}）+
     *                {@code target}（仅 EMAIL/PHONE 必填）
     * @return mfa-server enroll 响应（含 {@code factorId} + 类型相关字段）
     * @throws BizException {@code MFA-ENROLL-FAILED}（未登录 / mfa 调用失败 /
     *                      mfa 返回 {@code !success}）
     */
    @PostMapping("/factors/enroll")
    public Result<EnrollResponse> enrollFactor(@Valid @RequestBody EnrollRequest request) {
        // 鉴权：必须已 username/password 登录（MfaAuthorizationManager 之前放过
        // OAuth2 authorize 请求 → 用户必然在 session 里）。这里再做一次防御性检查，
        // 防止有人直接 curl 调用本端点而绕过授权。
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        if (current == null) {
            throw new BizException(
                    TotpAuthorityNames.ERROR_CODE_TOTP_VERIFY_FAILED,
                    "auth.session.invalid");
        }

        // X-User-Context 由 FeignConfig.requestInterceptor 从 SecurityContextHolder
        // 自动识别（AuthUser principal）并填入 —— 与本端点的鉴权链路一致。
        Result<EnrollResponse> resp = mfaFeignClient.enroll(request);
        if (resp == null || !resp.isSuccess() || resp.getData() == null) {
            String msg = resp != null ? resp.getErrorMessage() : "auth.mfa.call.failed";
            log.info("[auth-server] mfa enroll failed resp={}", resp);
            throw new BizException(
                    TotpAuthorityNames.ERROR_CODE_TOTP_VERIFY_FAILED,
                    msg != null ? msg : "auth.mfa.unavailable");
        }

        log.info("[auth-server] mfa enrolled factorId={} type={}",
                resp.getData().getFactorId(), resp.getData().getFactorType());
        return resp;
    }

    /**
     * 校验 6 位 TOTP 码并把 {@link TotpAuthorityNames#TOTP_VERIFIED}
     * 加入当前 session 的 {@code Authentication.authorities}，然后从
     * {@link RequestCache} 取 {@link SavedRequest} 把跳转 URL 作为
     * {@code data} 返回给前端。
     *
     * <p>根据 {@link EnrollVerifyRequest#isEnroll()} 决定调
     * {@link MfaFeignClient#verifyAndActivate}（enroll=true，PENDING→BOUND）还是
     * {@link MfaFeignClient#verifyBoundTotp}（enroll=false，仅 bump sign_count）。
     *
     * <p><b>返回 redirect URL：</b>参考
     * {@code LoginAuthenticationSuccessHandler#writeRedirectJson}，从
     * {@link HttpSessionRequestCache} 取 SavedRequest；没有就返回
     * {@code Result.ok("")}（前端按"无跳转目标"处理，例如刷新当前页）。
     *
     * @param request {@code factorId}（来自 {@link MfaFeignClient#listFactors()} 或
     *                enroll 响应）+ 用户提交的 6 位 TOTP 码 + {@code enroll} 标志
     * @return 成功时 {@code data} 为 SavedRequest URL（或 {@code ""} 无 SavedRequest 时）
     * @throws BizException {@code MFA-TOTP-VERIFY-FAILED}（未登录 / mfa 调用失败）
     */
    @PostMapping("/totp/verify")
    public Result<String> verifyTotp(@Valid @RequestBody EnrollVerifyRequest request,
                                     HttpServletRequest httpRequest,
                                     HttpServletResponse httpResponse) {
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        if (current == null || !(current.getPrincipal() instanceof AuthUser authUser)) {
            throw new BizException(
                    TotpAuthorityNames.ERROR_CODE_TOTP_VERIFY_FAILED,
                    "auth.session.invalid");
        }

        // 调 mfa-server 完成 RFC 6238 + sign_count CAS 校验
        // X-User-Context 由 FeignConfig.requestInterceptor 从 SecurityContextHolder 自动识别填入。
        Result<Factor> resp = request.isEnroll()
                ? mfaFeignClient.verifyAndActivate(request)
                : mfaFeignClient.verifyBoundTotp(request);
        if (resp == null || !resp.isSuccess() || resp.getData() == null) {
            String msg = resp != null ? resp.getErrorMessage() : "auth.mfa.call.failed";
            log.info("[auth-server] totp verify failed userId={} enroll={} resp={}",
                    authUser.getUserId(), request.isEnroll(), resp);
            throw new BizException(
                    TotpAuthorityNames.ERROR_CODE_TOTP_VERIFY_FAILED,
                    msg != null ? msg : "auth.mfa.code.invalid");
        }

        // 合并 authorities —— 把 TOTP_VERIFIED 加进去（避免重复加）
        List<GrantedAuthority> merged = new ArrayList<>(current.getAuthorities().size() + 1);
        boolean alreadyHas = false;
        for (GrantedAuthority a : current.getAuthorities()) {
            if (TotpAuthorityNames.TOTP_VERIFIED.equals(a.getAuthority())) {
                alreadyHas = true;
            }
            merged.add(a);
        }
        if (!alreadyHas) {
            merged.add(new SimpleGrantedAuthority(TotpAuthorityNames.TOTP_VERIFIED));
        }

        // 重建 UsernamePasswordAuthenticationToken，保持原 principal 和 credentials
        UsernameAuthentication newAuth = new UsernameAuthentication(authUser, merged);
        newAuth.setDetails(current.getDetails());

        // 强制写回 session —— 默认 repo 只在 chain 结束时 save，
        // controller 是 chain 中段调用，必须显式 saveContext。
        SecurityContext newCtx = SecurityContextHolder.createEmptyContext();
        newCtx.setAuthentication(newAuth);
        SecurityContextHolder.setContext(newCtx);
        securityContextRepository.saveContext(newCtx, httpRequest, httpResponse);

        // 与 LoginAuthenticationSuccessHandler#writeRedirectJson 对齐：
        // 从 RequestCache 取 SavedRequest URL 作为 data 返回，让前端能跳回
        // 用户登录前 Spring Security 缓存的目标（典型为 /api/auth-server/oauth2/authorize?...）。
        // 没有 SavedRequest 时返回 ""，前端按"无跳转目标"处理。
        SavedRequest savedRequest = requestCache.getRequest(httpRequest, httpResponse);
        String redirectUrl = savedRequest != null ? savedRequest.getRedirectUrl() : "";

        log.info("[auth-server] totp verified userId={} factorId={} enroll={} redirectUrl={}",
                authUser.getUserId(), request.getFactorId(), request.isEnroll(), redirectUrl);
        return Result.ok(redirectUrl);
    }
}