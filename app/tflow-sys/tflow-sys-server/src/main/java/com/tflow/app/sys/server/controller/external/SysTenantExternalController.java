package com.tflow.app.sys.server.controller.external;

import com.tflow.app.sys.api.feign.external.ExternalTenantFeignClient;
import com.tflow.app.sys.server.entity.SysmTenant;
import com.tflow.app.sys.server.service.SysmTenantService;
import com.tflow.app.sys.server.support.SysmTenantStatusCache;
import lombok.RequiredArgsConstructor;
import org.apache.hc.core5.http.MethodNotSupportedException;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 商户状态内部接口 —— 供各资源服务器的 {@code TenantAwareFilter} 调用。
 *
 * <p><b>只回答一个问题：</b>「这家商户还能不能进来」。数据来自
 * {@link SysmTenantStatusCache}（Redis，未命中回表 {@code sys_tenant}），
 * 商户状态变更时由商户管理在事务提交后写缓存，所以禁用 / 注销是立刻生效的，
 * 不用等对方令牌过期。
 */
@RestController
@RequestMapping("/external/sys-server/tenant")
@RequiredArgsConstructor
public class SysTenantExternalController implements ExternalTenantFeignClient {

    private final SysmTenantStatusCache tenantStatusCache;
    private final SysmTenantService tenantService;

    @Override
    public boolean isBlocked(Long tenantId) {
        return tenantStatusCache.isBlocked(tenantId);
    }

    @Override
    public String getTenantCode(Long tenantId) {
        throw new RuntimeException("not support");
    }
}
