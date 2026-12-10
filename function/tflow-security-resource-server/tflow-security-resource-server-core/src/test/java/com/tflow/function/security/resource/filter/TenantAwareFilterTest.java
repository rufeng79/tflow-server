package com.tflow.function.security.resource.filter;

import com.tflow.function.common.context.TenantContextHolder;
import com.tflow.function.common.security.authentication.UsernameAuthentication;
import com.tflow.function.common.security.entity.AuthUser;
import com.tflow.function.security.resource.tenant.TenantBlacklist;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 商户黑名单在租户过滤器上的表现
 */
class TenantAwareFilterTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    /** 9 号商户被禁用，其余正常 —— 只需要判定，不需要真 Redis / 真 Feign */
    private final TenantBlacklist blacklist = tenantId -> Long.valueOf(9L).equals(tenantId);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("正常商户放行，租户上下文按令牌里的租户设置")
    void passesNormalTenant() throws Exception {
        authenticate(3L);
        AtomicLong tenantInChain = new AtomicLong();

        MockHttpServletResponse response = doFilter(new MockHttpServletRequest("GET", "/api/sys-server/currentUser"),
                () -> tenantInChain.set(TenantContextHolder.getTenantId()));

        assertEquals(200, response.getStatus());
        assertEquals(3L, tenantInChain.get());
        // finally 里清掉了，避免线程复用把租户带给下一个请求
        assertNull(TenantContextHolder.getTenantId());
    }

    @Test
    @DisplayName("被停用的商户直接 403，不进后续链路")
    void rejectsBlockedTenant() throws Exception {
        authenticate(9L);
        AtomicBoolean passed = new AtomicBoolean();

        MockHttpServletResponse response = doFilter(
                new MockHttpServletRequest("GET", "/api/sys-server/currentUser"), () -> passed.set(true));

        assertEquals(403, response.getStatus());
        assertFalse(passed.get(), "被停用的商户不该进 filter chain");
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertTrue(body.contains(TenantAwareFilter.BLACKLISTED_TENANT_CODE), body);
    }

    @Test
    @DisplayName("平台用户不受限制 —— 要能进被停用的商户做善后")
    void platformUserBypassesBlacklist() throws Exception {
        // 平台租户自己肯定不在黑名单里，但他在看 9 号（已停用）的数据
        authenticate(1L);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/sys-server/tenants");
        request.addHeader("X-Tenant-ID", "9");
        AtomicLong tenantInChain = new AtomicLong();

        MockHttpServletResponse response = doFilter(request,
                () -> tenantInChain.set(TenantContextHolder.getTenantId()));

        assertEquals(200, response.getStatus());
        assertEquals(9L, tenantInChain.get());
    }

    /**
     * 跑一次过滤器；chain 里可以断言 / 记录当前上下文
     */
    private MockHttpServletResponse doFilter(MockHttpServletRequest request, Runnable chain) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new TenantAwareFilter(blacklist, JSON_MAPPER).doFilter(request, response, (req, res) -> chain.run());
        return response;
    }

    private void authenticate(Long tenantId) {
        AuthUser user = new AuthUser(tenantId, 100L + tenantId, "u" + tenantId, null, Set.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernameAuthentication(user));
    }
}
