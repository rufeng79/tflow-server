package com.tflow.app.sys.api.feign;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * 商户状态（黑名单）的 Feign 端点 —— 由各资源服务器的 {@code TenantAwareFilter} 调用。
 *
 * <p>目标服务：{@code sys-server} 暴露的 {@code SysTenantInternalController}
 * （{@code /internal/tenant}）。
 *
 * <p><b>为什么要回 sys 查：</b>商户状态是平台侧维护的档案，只有 sys-server 写它；
 * 各资源服务器每个请求都要判定「这家商户还能不能进来」，所以把判定收口到
 * sys-server 的内部接口，结果缓存在 Redis 里，其它服务不再各自实现一份
 * （也不强依赖 Redis —— 有 HTTP 就够了）。
 *
 * <p><b>{@code X-User-Context} header：</b>由
 * {@code tflow-open-feign.FeignConfig.requestInterceptor} 从
 * {@code SecurityContextHolder} 自动填充，调用方不需要显式透传。
 */
@FeignClient(
        name = "sys-server",
        path = "/internal/tenant"
)
public interface TenantFeignClient {

    /**
     * 这个商户是否已被禁用 / 注销
     *
     * @param tenantId 商户 id
     * @return {@code true} 表示状态不是「正常」，调用方应当拒绝请求；
     * 商户不存在也按 {@code true} 处理（已删除的商户不该还能访问）
     */
    @GetMapping("/{tenantId}/blocked")
    boolean isBlocked(@PathVariable("tenantId") Long tenantId);

    /**
     * 按商户 id 取租户编码（{@code sys_tenant.tenant_code}）。
     *
     * <p>给各服务的 {@code TenantContextHolder#getTenantCode()} 懒加载用：请求只带了
     * tenant id（令牌 / X-Tenant-ID）而没带 tenant code 时回查一次。租户编码是稳定档案，
     * 调用方拿到后会缓存在线程上下文里，同一请求不重复查；这里不额外加缓存。
     *
     * @param tenantId 商户 id
     * @return 租户编码；商户不存在返回 {@code null}
     */
    @GetMapping("/{tenantId}/code")
    String getTenantCode(@PathVariable("tenantId") Long tenantId);
}
