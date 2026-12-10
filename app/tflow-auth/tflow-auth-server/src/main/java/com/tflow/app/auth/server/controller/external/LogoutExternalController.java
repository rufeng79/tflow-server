package com.tflow.app.auth.server.controller.external;

import com.tflow.app.auth.api.feign.AuthServerLogoutFeignClient;
import com.tflow.app.auth.api.feign.external.ExternalAuthServerLogoutFeignClient;
import com.tflow.app.auth.server.controller.LogoutInternalController;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.web.authentication.logout.LogoutFilter;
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
@RequestMapping("/external/auth-server")
public class LogoutExternalController extends LogoutInternalController implements ExternalAuthServerLogoutFeignClient {

    public LogoutExternalController(OAuth2AuthorizationService authorizationService) {
        super(authorizationService);
    }
}