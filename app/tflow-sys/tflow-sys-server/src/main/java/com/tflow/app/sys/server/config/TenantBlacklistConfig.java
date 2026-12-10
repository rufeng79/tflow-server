package com.tflow.app.sys.server.config;

import com.tflow.app.sys.server.support.SysmTenantStatusCache;
import com.tflow.function.security.resource.tenant.TenantBlacklist;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * sys-server 自己的商户黑名单实现。
 *
 * <p>本模块就是「商户状态」的写入方，判定所需的缓存（{@link SysmTenantStatusCache}）
 * 就在进程内，直接读即可 —— 没必要每个请求都走一次
 * {@code TenantFeignClient} 自己调自己。其它资源服务器没有这个 bean，
 * 由 {@code ResourceServerSecurityConfig} 退回走内部接口。
 */
@Configuration(proxyBeanMethods = false)
public class TenantBlacklistConfig {

    @Bean
    public TenantBlacklist tenantBlacklist(SysmTenantStatusCache tenantStatusCache) {
        return tenantStatusCache::isBlocked;
    }
}
