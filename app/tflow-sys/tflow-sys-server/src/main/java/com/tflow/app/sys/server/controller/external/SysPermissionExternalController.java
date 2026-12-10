package com.tflow.app.sys.server.controller.external;

import com.tflow.app.sys.api.feign.external.ExternalPermissionFeignClient;
import com.tflow.app.sys.server.controller.internal.SysPermissionInternalController;
import com.tflow.app.sys.server.service.SysOAuthClientService;
import com.tflow.app.sys.server.service.SysUserPermissionSnapshotService;
import com.tflow.app.sys.server.service.SysmPermissionService;
import com.tflow.app.sys.server.support.SysmTenantStatusCache;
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
@RequestMapping("/external/sys-server/permission")
public class SysPermissionExternalController extends SysPermissionInternalController implements ExternalPermissionFeignClient {

    public SysPermissionExternalController(SysmPermissionService permissionService, SysOAuthClientService oauthClientService, SysUserPermissionSnapshotService snapshotService) {
        super(permissionService, oauthClientService, snapshotService);
    }
}
