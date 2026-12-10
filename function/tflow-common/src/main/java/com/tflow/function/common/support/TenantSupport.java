package com.tflow.function.common.support;

import com.tflow.function.common.security.UserUtils;

import java.util.Set;
import java.util.function.Supplier;

/**
 * 租户判定 —— 「当前操作的人是不是平台租户」「是不是超级管理员」好几个服务都要问，收口到这里。
 *
 * <p>平台租户就是 tenant 1（见 {@code changelog-0.3.sql} 里 seed 的
 * {@code admin} 商户）：它拥有全部平台能力，其它租户只管自己那一份。
 */
public final class TenantSupport {

    /**
     * 平台租户 id
     */
    public static final Long PLATFORM_TENANT_ID = 1L;

    /**
     * 超级管理员角色码 —— {@code sys_role.role_code}（小写下划线风格）。
     *
     * <p>用角色码而不是 seed 里写死的 id 判定，将来重排 role id 也不会误判。
     */
    public static final String SUPER_ADMIN_ROLE_CODE = "super_admin";

    private TenantSupport() {
    }

    /**
     * 当前登录用户是不是平台租户（tenant_id = 1）。
     *
     * <p>取的是 token 里的 {@code tenant_id} claim —— 也就是这个人属于哪个租户，
     * 而不是「他在操作哪个租户的数据」。
     */
    public static boolean isPlatformTenant() {
        return PLATFORM_TENANT_ID.equals(UserUtils.currentTenantId());
    }

    /**
     * 当前登录用户是不是超级管理员 —— <b>先判商户，再判角色</b>。
     *
     * <p>两步的顺序是有意义的，不能颠倒：
     * <ol>
     *   <li><b>商户</b>：{@code super_admin} 是平台级角色，只在平台租户内生效。
     *       非平台商户的人即便被挂了同名角色，也不算超管 —— 否则
     *       {@code hasRole('super_admin')} 的端点（归档、MFA 管理）会对租户放开。</li>
     *   <li><b>角色</b>：确认是平台商户之后，才去看他有没有这个角色。</li>
     * </ol>
     *
     * <p>把「查 {@code super_admin} 的角色 id」做成 {@link Supplier} 而不是直接传 {@code Long}，
     * 就是为了让第一步真正前置：非平台商户连这一次查询都不用发。
     *
     * @param ownedRoleIds          该用户拥有的角色 id 集合（通常来自权限快照）
     * @param superAdminRoleIdSupplier 查 {@code super_admin} 角色 id 的回调；确认是平台商户后才会被调用一次
     * @return 平台商户 ∧ 拥有 {@code super_admin} 角色
     */
    public static boolean isSuperAdmin(Set<Long> ownedRoleIds, Supplier<Long> superAdminRoleIdSupplier) {
        // 第一步：不是平台商户，直接否定，后面什么都不用查
        if (!isPlatformTenant()) {
            return false;
        }
        if (ownedRoleIds == null || ownedRoleIds.isEmpty()) {
            return false;
        }
        // 第二步：平台商户才去解析 super_admin 的角色 id
        Long superAdminRoleId = superAdminRoleIdSupplier.get();
        return superAdminRoleId != null && ownedRoleIds.contains(superAdminRoleId);
    }
}
