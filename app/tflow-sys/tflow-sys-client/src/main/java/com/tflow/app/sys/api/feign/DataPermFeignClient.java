package com.tflow.app.sys.api.feign;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

/**
 * 数据权限的 Feign 端点 —— 由各资源服务器的 {@code DataPermProvider} 调用。
 *
 * <p>目标服务：{@code sys-server} 暴露的 {@code SysDataPermInternalController}
 * （{@code /internal/data-perm}）。
 *
 * <p><b>只返回「权限点对应哪些角色」</b>：用户当前岗位、额外角色、范围都写在 JWT 里，
 * 调用方从自己的 {@code AuthUser} 就能拿到，不需要回 sys 查；
 * 只有「这个权限点被授给了哪些角色」是全局配置，必须问 sys-server。
 *
 * <p>sys-server 侧按租户 + client 把这份映射缓存成 Redis hash
 * （{@code sys-server:data-perm:{tenantId}:{clientCode}}，field = 权限 code），
 * 缓存未命中时用 Redisson 分布式锁挡住并发回源。
 *
 * <p><b>{@code X-User-Context} header：</b>由
 * {@code tflow-open-feign.FeignConfig.requestInterceptor} 从
 * {@code SecurityContextHolder} 自动填充 —— Feign 方法签名不接收此 header，
 * 调用方无需显式透传。
 */
@FeignClient(
        name = "sys-server",
        path = "/internal/data-perm"
)
public interface DataPermFeignClient {

    /**
     * 某个权限点被授予的角色 id
     *
     * @param clientName 调用方的应用名（= OAuth 的 client_id 字符串，如 {@code "bpm-server"}）——
     *                   {@code permission} 表按 client 隔离，同一个 code 在不同 client 下是不同行
     * @param permCode   权限标识，如 {@code user:data:list}
     * @return 角色 id 列表；权限点没有绑任何角色时返回空列表
     */
    @GetMapping("/client/{clientName}/permissions/{permCode}/roles")
    List<Long> listRoleIds(@PathVariable("clientName") String clientName,
                           @PathVariable("permCode") String permCode);
}
