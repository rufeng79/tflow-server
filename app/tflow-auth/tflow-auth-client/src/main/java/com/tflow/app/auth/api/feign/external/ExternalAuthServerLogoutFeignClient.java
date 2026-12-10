package com.tflow.app.auth.api.feign.external;

import com.tflow.app.auth.api.feign.AuthServerLogoutFeignClient;
import org.springframework.cloud.openfeign.FeignClient;

/**
 * 调用 Authorization Server 登出端点的 Feign 接口。
 *
 * <p><b>目标服务：</b>{@code tflow-security-authorization-server} 暴露的 {@code LogoutController}
 * （{@code POST /internal/oauth2/logout}），由它读 {@code X-RefreshToken} header 调
 * {@link org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService}
 * 完成 token 撤销（删除 {@code oauth2_authorization} 表里对应行）。
 *
 * <p><b>使用方：</b>{@code tflow-security-resource-server} 的
 * {@code ResourceServerLogoutHandler} 在本地清完 cookie 之后调本接口，让 auth-server 真正撤销
 * 服务端授权。Feign 自动从 {@code FeignConfig.requestInterceptor()} 带上当前用户的 JWT，
 * 满足 auth-server 端链路的 {@code authorizeHttpRequests().anyRequest().authenticated()} 要求。
 *
 * <p><b>命名空间约定：</b>{@code /internal/**} 是服务间调用命名空间（{@code ServiceAuthenticationFilter}
 * 守护的链路），与面向前端用户的 {@code /api/**} / {@code /api/auth-server/oauth2/connect/logout} 错开 —
 * 旧版 {@code /api/auth-server/oauth2/logout} 端点保留以兼容其它调用方。
 *
 * <p><b>幂等：</b>refresh token 已失效（已过期或被吊销过）时，auth-server 端按 no-op 处理，
 * 不抛错。HTTP 状态固定 200，body 为 {@code Result.ok()}。
 */
@FeignClient(
        name = "auth-server",
        url = "https://${oauth2.server.domain.api:api.myservice.xin}",
        path = "/external/auth-server",
        primary = false
)
public interface ExternalAuthServerLogoutFeignClient extends AuthServerLogoutFeignClient {


}