package com.tflow.function.security.resource.tenant;

/**
 * 商户黑名单 —— 被禁用 / 注销 / 删除的商户进去，鉴权链路上直接拒绝。
 *
 * <p><b>判定不在本进程做：</b>商户状态是平台侧维护的档案，判定统一走
 * sys-server 的内部接口（{@code TenantFeignClient}），结果在 sys-server 侧
 * 用 Redis 缓存。本模块只保留这一个读取口，资源服务器不各自查库、也不强依赖 Redis。
 *
 * <p><b>默认实现：</b>{@link FeignTenantBlacklist}（HTTP 回 sys 查）。
 * sys-server 自己则注册一个直读本地缓存的实现，避免「自己调自己」多一跳 ——
 * 见 sys-server 的 {@code TenantBlacklistConfig}。
 *
 * <p><b>过滤器里的用法：</b>{@code TenantAwareFilter} 解析出本次请求的商户后判定，
 * 命中直接 403。平台用户不受限制 —— 他们要能进被停用的商户做善后
 * （重新启用、查数据都走同一个入口）。
 */
public interface TenantBlacklist {

    /**
     * 这个商户是否已被禁用 / 注销 / 删除
     *
     * @param tenantId 商户 id，{@code null} 表示没有租户上下文，按「不在黑名单」处理
     */
    boolean isBlocked(Long tenantId);
}
