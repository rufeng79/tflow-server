package com.tflow.app.sys.api.feign;

import com.tflow.app.sys.api.dto.UserDetail;
import com.tflow.app.sys.api.fallback.AuthDbUserServiceFallbackFactory;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * 资源服务器侧 {@code IUserService} 的 Feign 端点契约。
 *
 * <p>对应 {@code tflow-auth-db} 的 {@code SysUserInternalController} 中
 * 路径前缀 {@code /internal/user-detail} 的 4 个 GET 端点。
 *
 * <p>返回的 {@link UserDetail} 在消费方（{@code tflow-security-resource-server}）
 * 的 {@code FeignUserService} 里被转换为 {@code AuthUser} / {@code UserInfo}。
 *
 * <p>路径有意与 {@link UserDirectoryFeignClient}（{@code /internal/users}）错开，
 * 避免两个 FeignClient 同时注册相同前缀导致 RequestMapping 冲突。
 *
 * <p><b>{@code X-User-Context} header：</b>由
 * {@code tflow-open-feign.FeignConfig.requestInterceptor} 从
 * {@code SecurityContextHolder} 自动填充（{@link com.tflow.security.common.entity.AuthUser}
 * principal 或 {@code UserContextHolder.withUser(...)} 设置的
 * {@link com.tflow.security.common.authentication.UserContextPrincipal}）——
 * Feign 方法签名不接收此 header，调用方无需显式透传。
 */
@FeignClient(
        name = "sys-server",
        path = "/internal/user-detail",
        fallbackFactory = AuthDbUserServiceFallbackFactory.class
)
public interface AuthDbUserServiceFeignClient {

    /**
     * 按 id 查询用户详情。
     *
     * @param id 用户主键（{@code @PathVariable}）
     * @return 用户详情；用户不存在时返回 {@code null}
     */
    @GetMapping("/{id}")
    UserDetail loadById(@PathVariable("id") Long id);

    @GetMapping("/by-username/{username}")
    UserDetail loadByUsername(@PathVariable("username") String username);

    @GetMapping("/by-email/{email}")
    UserDetail loadByEmail(@PathVariable("email") String email);

    @GetMapping("/by-phone/{phone}")
    UserDetail loadByPhone(@PathVariable("phone") String phone);
}