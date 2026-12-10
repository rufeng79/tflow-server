package com.tflow.function.security.resource.tenant;

import com.tflow.app.sys.api.feign.TenantFeignClient;
import lombok.extern.slf4j.Slf4j;

/**
 * 走 sys-server 内部接口的黑名单实现 —— 各资源服务器的默认实现。
 *
 * <p><b>为什么不在本地查 Redis：</b>键名、写入时机、商户不存在怎么算，
 * 这些都属于商户档案的语义，只有 sys-server 说得准；本模块只负责「问一句」。
 * 顺带也解掉了 bpm-server 这类没接 Redis 的进程 —— 有 HTTP 就能判定。
 *
 * <p><b>调用失败时不阻断业务：</b>sys-server 不可达 / 超时就按「不在黑名单」放行并打日志。
 * 反过来（失败就拦）会让 sys-server 抖动放大成整平台 403，代价不成比例。
 */
@Slf4j
public class FeignTenantBlacklist implements TenantBlacklist {

    private final TenantFeignClient tenantFeignClient;

    public FeignTenantBlacklist(TenantFeignClient tenantFeignClient) {
        this.tenantFeignClient = tenantFeignClient;
    }

    @Override
    public boolean isBlocked(Long tenantId) {
        if (tenantId == null) {
            return false;
        }
        try {
            return tenantFeignClient.isBlocked(tenantId);
        } catch (RuntimeException e) {
            log.warn("查询商户状态失败，按未拉黑放行：tenantId={}", tenantId, e);
            return false;
        }
    }
}
