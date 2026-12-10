package com.tflow.app.auth.server.controller;

import com.tflow.app.auth.api.feign.AuthServerLogoutFeignClient;
import com.tflow.function.common.struct.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.web.authentication.logout.LogoutFilter;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 登出 Controller：接收 Feign 调用，根据 {@code X-RefreshToken} header 撤销 OAuth2 授权。
 *
 * <p><b>两个端点：</b>
 * <ul>
 *   <li>{@code POST /api/auth-server/oauth2/logout} —— 老端点（{@link #logoutInternal(String)}），保留以兼容旧版
 *       {@code AuthServerLogoutFeignClient} 调用方或其它仍在用旧路径的代码。</li>
 *   <li>{@code POST /internal/oauth2/logout} —— 新端点（{@link #logoutInternal(String)}），
 *       由新版 {@link AuthServerLogoutFeignClient} 调用，对齐 {@code /internal/**} 服务间调用约定
 *       （{@link LogoutFilter} 守护的链路）。</li>
 * </ul>
 * 两端点逻辑等价：缺失 refresh token / token 已失效 时返回 {@code Result.ok()}，不写 4xx。
 * OAuth2 登出本身是 best-effort——客户端可能 cookie 已清、token 已过期，调用方不应该因
 * "重复登出"而失败。
 *
 * <p><b>类级 {@code @RequestMapping} 不写：</b>两个方法各自声明完整路径，避免
 * {@code AuthServerLogoutFeignClient} 接口方法的 {@code @PostMapping("/oauth2/logout")}
 * 与类级前缀拼出歧义路径。
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/internal")
public class LogoutInternalController implements AuthServerLogoutFeignClient {

    private final OAuth2AuthorizationService authorizationService;

    /**
     * 新端点 {@code POST /internal/oauth2/logout} —— 由新版
     * {@link AuthServerLogoutFeignClient}（{@code path="/internal"}）调用。
     *
     * <p>逻辑与 {@link #logoutInternal(String)} 一致（缺失 / 失效 token → {@code Result.ok()}，
     * 有效 token → 删 {@code oauth2_authorization} 对应行 → {@code Result.ok()}）。
     * 唯一区别：refresh token 通过 {@code @RequestHeader("X-RefreshToken")} 从 header
     * 显式绑定（{@link #logoutInternal(String)} 没绑 header，所以老端点实际上一直在走
     * "无 token" 幂等分支 —— 是 pre-existing 的接口契约 bug，这里不修）。</p>
     */
    public Result<Void> logoutInternal(
            @RequestHeader(value = "X-RefreshToken", required = false) String refreshToken) {
        if (!StringUtils.hasText(refreshToken)) {
            return Result.ok();
        }

        OAuth2Authorization authorization = authorizationService.findByToken(refreshToken, OAuth2TokenType.REFRESH_TOKEN);
        if (authorization == null) {
            return Result.ok();
        }

        authorizationService.remove(authorization);
        return Result.ok();
    }
}