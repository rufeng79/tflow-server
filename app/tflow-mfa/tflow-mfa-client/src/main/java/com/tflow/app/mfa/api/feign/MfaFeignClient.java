package com.tflow.app.mfa.api.feign;

import com.tflow.app.mfa.api.dto.EnrollRequest;
import com.tflow.app.mfa.api.dto.EnrollResponse;
import com.tflow.app.mfa.api.dto.EnrollVerifyRequest;
import com.tflow.app.mfa.api.dto.Factor;
import com.tflow.app.mfa.api.fallback.MfaFeignClientFallbackFactory;
import com.tflow.function.common.struct.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

/**
 * 调用 {@code tflow-mfa} 服务（{@code /internal/mfa} 命名空间）的 Feign 接口。
 *
 * <p><b>目标服务：</b>{@code tflow-mfa} 暴露的 {@code SysMfaInternalController}，
 * 路径前缀 {@code /internal/mfa}（与前端面向用户的 {@code /api/mfa-server} 命名空间错开）：
 * <ul>
 *     <li>{@code GET /factors} — 列当前用户已绑定（{@code status=1}）因子</li>
 *     <li>{@code POST /factors/enroll} — 发起绑定（TOTP 生成 secret + otpauthUri；EMAIL/PHONE 发码）</li>
 *     <li>{@code POST /enroll/verify} — 校验动态码并把因子从 PENDING 切到 BOUND</li>
 *     <li>{@code POST /factors/totp/verify-bound} — 已绑定 TOTP 因子二次校验
 *         （不切换 status，只 bump {@code sign_count}）</li>
 * </ul>
 *
 * <p><b>使用方：</b>{@code tflow-security-authorization-server} 的
 * {@code LoginAuthenticationSuccessHandler} 用 {@link #listFactors()} 判定用户是否已绑定 TOTP；
 * {@code MfaTotpVerificationController} 用 {@link #enroll(EnrollRequest)} 代理 mfa-server
 * 的 enroll 端点（{@code POST /api/auth-server/oauth2/mfa/factors/enroll}），用
 * {@link #verifyAndActivate(EnrollVerifyRequest)} /
 * {@link #verifyBoundTotp(EnrollVerifyRequest)} 完成 TOTP 校验，并把
 * {@code TOTP_VERIFIED} 加到 {@code SecurityContextHolder.authorities}。
 *
 * <p><b>{@code X-User-Context} header：</b>不通过方法参数传递，而是由
 * {@code tflow-open-feign.FeignConfig.requestInterceptor} 从调用方的
 * {@code SecurityContextHolder} 自动识别（{@link com.tflow.security.common.entity.AuthUser}
 * principal 或 {@code UserContextHolder.withUser(...)} 设置的
 * {@link com.tflow.security.common.authentication.UserContextPrincipal}）填入。
 * 这样调用方无需关心"在哪些场景需要透传 userId"，由 SecurityContext 集中管理。
 *
 * <p><b>鉴权：</b>mfa-server 端的 {@code /internal/mfa} 由
 * {@code tflow-security-resource-server} 的
 * {@code ServiceAuthenticationFilter} 守护 —— 校验
 * {@code Authorization: Bearer <service-jwt>}（必须 {@code client_only=true} +
 * 有 {@code cid} claim），并从 {@code X-User-Context} 头读 userId 写入 SecurityContextHolder。
 *
 * <p><b>服务名：</b>{@code ${tflow.mfa.name:mfa-server}}，默认 {@code mfa-server}，
 * 在 Nacos 注册中心解析到 mfa-server 实例；单进程部署（{@code tflow-auth-single}）
 * 同样依赖此名称。
 */
@FeignClient(
        name = "mfa-server",
        path = "/internal/mfa",
        fallbackFactory = MfaFeignClientFallbackFactory.class
)
public interface MfaFeignClient {

    /**
     * 列出当前用户已绑定（{@code status=1}）的因子。
     *
     * <p>返回的 {@link Factor} 列表由调用方按 {@link Factor#getFactorType()} 过滤；
     * 这里的最小实现不强制单一因子类型。
     *
     * @return {@code Result<List<Factor>>}，{@code success=true && data != null} 表示成功
     */
    @GetMapping("/factors")
    Result<List<Factor>> listFactors();

    /**
     * 发起绑定 MFA 因子 — 对应 mfa-server 内部 {@code SysMfaFactorService.enroll(userId, request)}。
     *
     * <p>TOTP 分支：插入 {@code status=PENDING} 行，生成 Base32 secret 并返回
     * {@link EnrollResponse#getSecret()} + {@link EnrollResponse#getOtpauthUri()}
     * （前端用其渲染 Google Authenticator 二维码）；
     * <br>EMAIL/PHONE 分支：投递 6 位验证码（mock 环境随响应返回
     * {@link EnrollResponse#getDevCode()}）。
     *
     * <p>调用方拿到的 {@link EnrollResponse#getFactorId()} 是 PENDING 行因子主键，
     * 传给 {@link #verifyAndActivate(EnrollVerifyRequest)}（{@code enroll=true}）
     * 完成首次验证。
     *
     * <p>该方法的存在是为了让 {@code /api/auth-server/oauth2/authorize} 拦截流程中的
     * 「未绑定 → 引导用户去绑定」分支能在 auth-server 的统一命名空间
     * （{@code /api/auth-server/oauth2/mfa}）下完成，避免前端直接调用 {@code /api/mfa-server/*}
     * 绕过 auth-server 网关层（CSRF / 日志 / 监控等）。
     *
     * @param request {@code type}（必填）+ {@code target}（仅 EMAIL/PHONE 必填）
     * @return enroll 响应（含 {@code factorId} + 类型相关字段）
     */
    @PostMapping("/factors/enroll")
    Result<EnrollResponse> enroll(@RequestBody EnrollRequest request);

    /**
     * 校验动态码并把因子从 {@code status=2}（PENDING）切到 {@code status=1}（BOUND）。
     *
     * <p>仅接受 PENDING 行的 {@code factorId}；调用方需保证传入的 factorId 来自 enroll 响应
     * 而不是 listFactors — 后者只会返回 BOUND 行，会触发 mfa-server 抛 {@code MFA-FACTOR-NOT-FOUND}。
     *
     * <p>对 TOTP 走真实 RFC 6238 校验 + sign_count 反重放 CAS；
     * 对 EMAIL/PHONE 走 mock 模式或 {@code enrollmentCodeStore}（取决于 {@code mfa.mock.enabled}）。
     *
     * @param request {@code factorId} + 用户提交的 6 位动态码 + {@code enroll=true}
     * @return 成功后 {@code data} 是激活后的因子（含 {@code status=BOUND}）
     */
    @PostMapping("/enroll/verify")
    Result<Factor> verifyAndActivate(@RequestBody EnrollVerifyRequest request);

    /**
     * 已绑定（{@code status=1}）TOTP 因子的二次校验 — 不切换 status，只 bump {@code sign_count}。
     *
     * <p>专门为 auth-server 端的「已绑定用户进入 /api/auth-server/oauth2/authorize 时需要重新敲一次码」
     * 场景设计。mfa-server 内部会查 BOUND TOTP 行（按 {@code sign_count} desc 取最新那行），
     * 复用 {@code verifyTotpCode(entity, code)} 私有逻辑（含 sign_count CAS 防重放），
     * 失败时抛 {@code MFA-CODE-INVALID}（{@code code} 错误 / 重放 / 解密失败）。
     *
     * <p>auth-server 端 verify 成功后会向 {@code SecurityContextHolder.authorities} 加
     * {@code TOTP_VERIFIED}，使下一次访问 {@code /api/auth-server/oauth2/authorize} 时
     * {@code MfaAuthorizationManager} 直接放行。
     *
     * @param request {@code factorId}（来自 {@link #listFactors()}）+ 用户提交的 6 位动态码
     *                + {@code enroll=false}（默认）
     * @return 成功后 {@code data} 是该 BOUND 因子（{@code status} 仍为 BOUND）
     */
    @PostMapping("/factors/totp/verify-bound")
    Result<Factor> verifyBoundTotp(@RequestBody EnrollVerifyRequest request);
}