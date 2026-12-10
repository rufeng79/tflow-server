package com.tflow.function.common.support;

import com.tflow.function.common.security.authentication.UsernameAuthentication;
import com.tflow.function.common.security.entity.AuthUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 超管判定 —— 重点是<b>顺序</b>：先商户、后角色。
 */
class TenantSupportTest {

    private static final Long SUPER_ADMIN_ROLE_ID = 1L;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("平台商户 + 有 super_admin 角色 → 是超管")
    void platformTenantWithRoleIsSuperAdmin() {
        authenticate(TenantSupport.PLATFORM_TENANT_ID);

        assertTrue(TenantSupport.isSuperAdmin(Set.of(SUPER_ADMIN_ROLE_ID),
                () -> SUPER_ADMIN_ROLE_ID));
    }

    @Test
    @DisplayName("平台商户但没有这个角色 → 不是超管")
    void platformTenantWithoutRoleIsNotSuperAdmin() {
        authenticate(TenantSupport.PLATFORM_TENANT_ID);

        assertFalse(TenantSupport.isSuperAdmin(Set.of(2L, 3L), () -> SUPER_ADMIN_ROLE_ID));
    }

    @Test
    @DisplayName("非平台商户即使挂了同名角色也不是超管")
    void nonPlatformTenantIsNeverSuperAdmin() {
        authenticate(2L);

        assertFalse(TenantSupport.isSuperAdmin(Set.of(SUPER_ADMIN_ROLE_ID),
                () -> SUPER_ADMIN_ROLE_ID));
    }

    @Test
    @DisplayName("先判商户：非平台商户不会去查角色 id")
    void doesNotResolveRoleIdForNonPlatformTenant() {
        authenticate(2L);
        AtomicInteger lookups = new AtomicInteger();

        assertFalse(TenantSupport.isSuperAdmin(Set.of(SUPER_ADMIN_ROLE_ID), () -> {
            lookups.incrementAndGet();
            return SUPER_ADMIN_ROLE_ID;
        }));

        // 顺序颠倒的话这里会变成 1 —— 那就等于每个租户的每次鉴权都多查一次 role 表
        assertTrue(lookups.get() == 0, "非平台商户不该触发角色 id 查询");
    }

    @Test
    @DisplayName("平台商户但没有任何角色 → 不是超管，也不查角色 id")
    void platformTenantWithoutAnyRoleDoesNotResolveRoleId() {
        authenticate(TenantSupport.PLATFORM_TENANT_ID);
        AtomicInteger lookups = new AtomicInteger();

        assertFalse(TenantSupport.isSuperAdmin(Set.of(), () -> {
            lookups.incrementAndGet();
            return SUPER_ADMIN_ROLE_ID;
        }));

        assertTrue(lookups.get() == 0, "空角色集不必查角色 id");
    }

    @Test
    @DisplayName("角色 id 解析不到（未 seed）→ 不是超管")
    void missingSuperAdminRoleIsNotSuperAdmin() {
        authenticate(TenantSupport.PLATFORM_TENANT_ID);

        assertFalse(TenantSupport.isSuperAdmin(Set.of(SUPER_ADMIN_ROLE_ID), () -> null));
    }

    @Test
    @DisplayName("未登录（token 里没有 tenant_id）→ 不是平台商户，也不是超管")
    void anonymousIsNeither() {
        assertFalse(TenantSupport.isPlatformTenant());
        assertFalse(TenantSupport.isSuperAdmin(Set.of(SUPER_ADMIN_ROLE_ID), () -> SUPER_ADMIN_ROLE_ID));
    }

    private void authenticate(Long tenantId) {
        AuthUser user = new AuthUser(tenantId, 100L, "u", null, Set.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernameAuthentication(user));
    }
}
