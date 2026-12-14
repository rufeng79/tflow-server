package com.tflow.function.security.resource.tenant;

import com.tflow.app.sys.api.feign.TenantFeignClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 走 sys-server 内部接口的黑名单实现 —— 关注「sys 挂了怎么办」
 */
class FeignTenantBlacklistTest {

    @Test
    @DisplayName("sys-server 说被停用就拦住")
    void blockedWhenSysServerSaysSo() {
        TenantBlacklist blacklist = new FeignTenantBlacklist(client(tenantId -> true));

        assertTrue(blacklist.isBlocked(9L));
    }

    @Test
    @DisplayName("sys-server 挂了按放行处理 —— 不能让它抖动放大成全平台 403")
    void failsOpenWhenSysServerUnavailable() {
        TenantBlacklist blacklist = new FeignTenantBlacklist(client(tenantId -> {
            throw new IllegalStateException("connection refused");
        }));

        assertFalse(blacklist.isBlocked(9L));
    }

    @Test
    @DisplayName("没有租户上下文就不发请求")
    void skipsNullTenant() {
        AtomicInteger calls = new AtomicInteger();
        TenantBlacklist blacklist = new FeignTenantBlacklist(client(tenantId -> {
            calls.incrementAndGet();
            return true;
        }));

        assertFalse(blacklist.isBlocked(null));
        assertEquals(0, calls.get(), "tenantId 为 null 时不该调 sys-server");
    }

    /** 用一个匿名实现把 isBlocked 的行为注入进来；getTenantCode 与本测试无关。 */
    private static TenantFeignClient client(java.util.function.Function<Long, Boolean> isBlocked) {
        return new TenantFeignClient() {
            @Override
            public boolean isBlocked(Long tenantId) {
                return isBlocked.apply(tenantId);
            }

            @Override
            public String getTenantCode(Long tenantId) {
                return null;
            }
        };
    }
}
