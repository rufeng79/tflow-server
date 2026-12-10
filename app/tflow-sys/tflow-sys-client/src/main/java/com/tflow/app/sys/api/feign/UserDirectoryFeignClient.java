package com.tflow.app.sys.api.feign;

import com.tflow.app.sys.api.dto.UserSummary;
import com.tflow.app.sys.api.fallback.UserDirectoryFallbackFactory;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * BPM 微服务查询用户信息的 Feign 端点。
 *
 * <p>目标服务：{@code tflow-auth-db} 暴露的 {@code SysUserInternalController}（{@code /internal/users}）。
 *
 * <p><b>{@code X-User-Context} header：</b>由
 * {@code tflow-open-feign.FeignConfig.requestInterceptor} 从
 * {@code SecurityContextHolder} 自动填充 —— Feign 方法签名不接收此 header，
 * 调用方无需显式透传。
 */
@FeignClient(
        name = "sys-server",
        path = "/internal/oauth-client",
        fallbackFactory = UserDirectoryFallbackFactory.class
)
public interface UserDirectoryFeignClient {

    /**
     * 按 id 查询用户概要（最小字段集，{@link UserSummary}）。
     *
     * @param id 用户主键（{@code @PathVariable}）
     * @return 用户概要；用户不存在时返回 {@code null}
     */
    @GetMapping("/{id}")
    UserSummary getUser(@PathVariable("id") Long id);

    @GetMapping("/by-username/{username}")
    UserSummary getUserByUsername(@PathVariable("username") String username);

    @GetMapping("/batch")
    List<UserSummary> getBatch(@RequestParam("ids") List<Long> ids);
}