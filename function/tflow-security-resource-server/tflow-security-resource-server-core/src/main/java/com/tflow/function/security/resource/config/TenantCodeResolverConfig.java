package com.tflow.function.security.resource.config;

import com.tflow.function.common.context.TenantContextHolder;
import com.tflow.function.security.resource.client.ResourceServerClients;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;

/**
 * 给 {@link TenantContextHolder} 的 tenant code 懒加载注册解析器。
 *
 * <p>解析走 sys-server 的内部接口（{@code TenantFeignClient#getTenantCode}），由
 * {@link ResourceServerClients} 注入 —— 内部 / 外部部署各自拿对应实现，公共代码不分支。
 * common 模块不能反向依赖 sys-client，所以用回调注册把这条依赖倒置过来。
 *
 * <p>只在真正用到 code 且缓存未命中时才发这次 Feign 调用，且调用结果回填线程上下文，
 * 同一请求只查一次；没有 tenant code 的请求（绝大多数）零额外开销。
 */
@Configuration
@RequiredArgsConstructor
public class TenantCodeResolverConfig {

    private final ResourceServerClients clients;

    @PostConstruct
    public void registerTenantCodeLoader() {
        TenantContextHolder.setTenantCodeLoader(clients.tenant()::getTenantCode);
    }
}
