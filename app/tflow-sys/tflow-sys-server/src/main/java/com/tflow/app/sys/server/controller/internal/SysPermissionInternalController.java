package com.tflow.app.sys.server.controller.internal;

import com.tflow.app.sys.api.dto.PermissionBatchCheckRequest;
import com.tflow.app.sys.api.dto.PermissionCheckRequest;
import com.tflow.app.sys.api.dto.PermissionNode;
import com.tflow.app.sys.api.feign.PermissionFeignClient;
import com.tflow.app.sys.server.service.SysOAuthClientService;
import com.tflow.app.sys.server.service.SysUserPermissionSnapshotService;
import com.tflow.app.sys.server.service.SysmPermissionService;
import com.tflow.function.common.struct.Result;
import com.tflow.function.common.support.TenantSupport;
import com.tflow.web.exception.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 权限校验内部端点 —— 由 {@code tflow-security-resource-server} 的
 * {@code ApiAuthorizationManager} 通过 Feign 调用。
 *
 * <p><b>路径：</b>{@code POST /internal/permission/user/{id}/client/{clientName}/permission/check}。
 * 路径前缀与 {@link PermissionFeignClient} 的 {@code path = "/internal/permission"}
 * 对齐；方法级 {@code @PostMapping} 由 Feign 接口继承，
 * 与本仓库其它内部 controller 风格一致（{@code SysUserInternalController} /
 * {@code SysUserDetailController}）。
 *
 * <p><b>数据来源：新版「系统管理」模块的表</b> —— 权限字典走
 * {@code permission}（{@code perm_code} + {@code client_id}）、角色走
 * {@code role}（{@code role_code}），「用户实际拥有什么」走
 * {@code sys_user_permission_snapshot}（用户权限快照）。
 *
 * <p><b>为什么用快照：</b>这个端点被每个 {@code hasAuthority(...)} 调用，
 * 原来每次都要沿着 {@code user_post → post_role} + {@code user_extra_role}
 * → {@code role_perm} 现算 4~5 条查询。授权关系是低频变更的，把结果物化成
 * 快照后，校验只需要：
 * <ol>
 *   <li>code → id（权限表唯一键，1 条）</li>
 *   <li>按 {@code user_id} 取 1 行快照，反序列化 {@code perm_ids} / {@code role_ids} 两个 JSON 数组</li>
 * </ol>
 * 快照由 {@code SysUserPermissionSnapshotService} 在所有授权变更点同步刷新。
 *
 * <p><b>校验链路（client → code → id → owned id 比对）：</b>
 * <ol>
 *   <li>路径变量 {@code clientName} 是调用方的应用名（= OAuth client_id 字符串，
 *       如 {@code "sys-server"}），先查 {@code sys_oauth_client} 拿到该 client
 *       的主键 id。</li>
 *   <li>入参 {@link PermissionCheckRequest#getEntities()} 是 role / permission
 *       <b>code</b> 集合（{@code hasRole('super_admin')} 或
 *       {@code hasAuthority('user:api:list')} 里的字面量）。</li>
 *   <li>查 {@code permission} / {@code role} 表，把 code 集合转成 id 集合。
 *       权限按 client 严格隔离（唯一键 {@code (client_id, perm_code)}），
 *       所以权限码只在<b>本 client 的作用域</b>里查；角色是全局的，不带 client 过滤。</li>
 *   <li>从该用户的快照行里直接取 permission id / role id 集合（两个 JSON 数组）。</li>
 *   <li>判断 owned id 集合 ⊇ 入参 id 集合（ALL）/ ∩ 入参 id 集合非空（ANY）。</li>
 * </ol>
 */
@RestController
@RequestMapping("/internal/permission")
@RequiredArgsConstructor
public class SysPermissionInternalController implements PermissionFeignClient {

    private final SysmPermissionService permissionService;
    private final SysOAuthClientService oauthClientService;
    private final SysUserPermissionSnapshotService snapshotService;

    public Result<Boolean> checkPermission(Long id, String clientName, PermissionCheckRequest request) {
        Long clientId = resolveClientId(clientName);

        // 角色集合只解析一次：SUPER_ADMIN 判定和「用户拥有的权限」都用它。
        // 走快照（一次索引查询），不再现算 user_post → post_role → role_perm
        Set<Long> ownedRoleIds = snapshotService.getRoleIds(id);

        Set<Long> requiredIds = resolveRequiredIds(clientId, request);
        if (requiredIds.isEmpty()) {
            boolean superAdmin = TenantSupport.isSuperAdmin(ownedRoleIds, this::superAdminRoleId);
            return Result.ok(superAdmin);
        }

        Set<Long> ownedIds = loadOwnedIds(id, ownedRoleIds, request.getAuthMatchEntity());
        if (ownedIds.isEmpty()) {
            // 用户没有任何角色授权 —— 除了超管，一律不放行。
            // 先判权限、再判是不是超管；超管的判定收口在 TenantSupport。
            boolean superAdmin = TenantSupport.isSuperAdmin(ownedRoleIds, this::superAdminRoleId);
            return Result.ok(superAdmin);
        }

        boolean authorized;
        if ("ALL".equalsIgnoreCase(request.getAuthMatchType())) {
            authorized = ownedIds.containsAll(requiredIds);
        } else {
            // ANY（默认）
            authorized = !Sets.disjoint(requiredIds, ownedIds);
        }

        if (authorized) {
            return Result.ok(true);
        }

        // 权限不够时再看是不是超管 —— 超管不看 role_perm / 角色授权
        boolean superAdmin = TenantSupport.isSuperAdmin(ownedRoleIds, this::superAdminRoleId);
        return Result.ok(superAdmin);
    }

    /**
     * 批量校验当前用户是否拥有传入的若干个权限 / 角色码 —— docs/API.md §6.9。
     *
     * <p>与 {@link #checkPermission} 的区别：本端点不区分 ROLE / AUTHORITY，
     * 对每个 code 同时按角色编码和权限编码两路查表，任一命中即视为该码被用户拥有。
     * 权限码只在本 client 的作用域里查；角色码是全局的。
     * SUPER_ADMIN 用户所有码返回 {@code true}。返回 map 的 key 集合与请求 {@code codes} 完全一致。
     *
     * <p>未知码默认返回 {@code false}（不抛错、不增删 key）。
     *
     * @param id         用户 ID（路径变量，由 Feign 客户端传过来）
     * @param clientName 资源服务器所属 client 的 OAuth client_id 字符串
     *                   （= 调用方 {@code spring.application.name}）
     * @param request    {@link PermissionBatchCheckRequest#getCodes()} 待校验码集合
     * @return {@code Result<Map<String, Boolean>>}
     */
    public Result<Map<String, Boolean>> checkPermissions(Long id,
                                                         String clientName,
                                                         PermissionBatchCheckRequest request) {
        Long clientId = resolveClientId(clientName);
        List<String> codes = request == null || request.getCodes() == null
                ? Collections.emptyList()
                : request.getCodes();

        // 输入校验：去掉 null / 空白，保留原顺序；每个有效码都会出现在返回 map 里
        List<String> normalizedCodes = new ArrayList<>(codes.size());
        for (String c : codes) {
            if (c != null && !c.isBlank()) {
                normalizedCodes.add(c);
            }
        }

        if (normalizedCodes.isEmpty()) {
            return Result.ok(Collections.emptyMap());
        }

        Set<Long> ownedRoleIds = snapshotService.getRoleIds(id);
        if (TenantSupport.isSuperAdmin(ownedRoleIds, this::superAdminRoleId)) {
            Map<String, Boolean> allTrue = new LinkedHashMap<>();
            for (String code : normalizedCodes) {
                allTrue.put(code, Boolean.TRUE);
            }
            return Result.ok(allTrue);
        }

        Set<Long> ownedPermissionIds = snapshotService.getPermIds(id);

        // 一次查询构建 code → id 映射，避免 per-code 的 N+1
        Map<String, Long> roleIdByCode = permissionService.getRoleIdByCodes(normalizedCodes);
        Map<String, Long> permissionIdByCode = permissionService.getPermIdByCodes(clientId, normalizedCodes);

        Map<String, Boolean> result = new LinkedHashMap<>();
        for (String code : normalizedCodes) {
            Long roleId = roleIdByCode.get(code);
            Long permissionId = permissionIdByCode.get(code);
            boolean owned = (roleId != null && ownedRoleIds.contains(roleId))
                    || (permissionId != null && ownedPermissionIds.contains(permissionId));
            result.put(code, owned);
        }
        return Result.ok(result);
    }

    /**
     * 某个用户在某 client 下的菜单树 —— 资源服务器 {@code MenuTreeFilter} 调用。
     *
     * <p>路径 {@code GET /internal/permission/user/{id}/client/{clientName}/menus}，
     * 与同族的两条校验端点保持同一套「用户 + client」定位方式。
     *
     * <p>菜单按 client 各存一份，所以必须先把 {@code clientName} 翻成
     * {@code sys_oauth_client.id}，否则同一个人的菜单会把所有 client 的都拼进来。
     *
     * @param id         用户 id
     * @param clientName 调用方的应用名（= OAuth client_id 字符串）
     * @return 组装好的菜单树
     */
    public Result<List<PermissionNode>> getMenus(Long id, String clientName) {
        Long clientId = resolveClientId(clientName);
        return Result.ok(permissionService.getMenuTree(id, clientId));
    }

    /**
     * 把调用方的应用名（OAuth client_id 字符串）翻译成 {@code sys_oauth_client.id} 主键。
     *
     * <p>新表 {@code permission} 按 client 严格隔离（唯一键
     * {@code (client_id, perm_code)}），查权限前必须先做这一步翻译。
     * 调用方（各资源服务器）只知道自己 {@code spring.application.name}，
     * 不需要在配置里维护会随环境漂移的数据库 id。
     *
     * @throws BizException client 不存在（配错应用名 / client 被删）—— 调用方据此拒绝放行
     */
    private Long resolveClientId(String clientName) {
        Long clientId = oauthClientService.getClientIdByClientId(clientName);
        if (clientId == null) {
            throw new BizException("validation.client.notfound");
        }
        return clientId;
    }

    /**
     * 入参 code → 入参 id（{@code role.id} 或 {@code permission.id}），
     * 由 {@link PermissionCheckRequest#getAuthMatchEntity()} 决定查哪张表。
     *
     * <p>权限码只在 {@code clientId} 的作用域里查 —— 同一个 {@code perm_code}
     * 在别的 client 下是不同的行、不同的 id，查到了也不能算数。
     * 角色码是全局唯一的，不带 client 过滤。
     */
    private Set<Long> resolveRequiredIds(Long clientId, PermissionCheckRequest request) {
        if ("ROLE".equalsIgnoreCase(request.getAuthMatchEntity())) {
            Map<String, Long> roleIdByCode = permissionService.getRoleIdByCodes(request.getEntities());
            Set<Long> roleIds = new LinkedHashSet<>(roleIdByCode.values());
            // super_admin 是平台级角色：非平台商户即便挂了同名角色，这条码也不成立。
            // 这样 hasRole('super_admin') 的端点（归档 / MFA 管理）与
            // TenantSupport.isSuperAdmin 走同一口径 —— 都是「先商户、后角色」。
            if (!TenantSupport.isPlatformTenant()) {
                Long superAdminRoleId = roleIdByCode.get(TenantSupport.SUPER_ADMIN_ROLE_CODE);
                if (superAdminRoleId != null) {
                    roleIds.remove(superAdminRoleId);
                }
            }
            return roleIds;
        }
        return new LinkedHashSet<>(
                permissionService.getPermIdByCodes(clientId, request.getEntities()).values());
    }

    /**
     * 该用户实际拥有的 id 集合：{@code ROLE} 查角色 id，其余查权限 id。
     *
     * @param userId       用户 id（权限 id 直接按用户查快照）
     * @param ownedRoleIds 已解析好的该用户角色 id 集合（避免重复查询）
     */
    private Set<Long> loadOwnedIds(Long userId, Set<Long> ownedRoleIds, String authMatchEntity) {
        if ("ROLE".equalsIgnoreCase(authMatchEntity)) {
            return ownedRoleIds;
        }
        return snapshotService.getPermIds(userId);
    }

    /**
     * {@code super_admin} 的角色 id —— 交给
     * {@link TenantSupport#isSuperAdmin(java.util.Set, java.util.function.Supplier)} 在
     * 「确认是平台商户之后」才调用。
     *
     * <p>用 role code 查（不依赖 seed id），即使将来 seed 重排 role id 也不会错。
     */
    private Long superAdminRoleId() {
        return permissionService.getRoleIdByCodes(Collections.singletonList(TenantSupport.SUPER_ADMIN_ROLE_CODE))
                .get(TenantSupport.SUPER_ADMIN_ROLE_CODE);
    }

    /**
     * 内部用集合工具，避免引入 Guava。
     */
    private static final class Sets {
        static boolean disjoint(Set<?> a, Set<?> b) {
            Set<?> smaller = a.size() < b.size() ? a : b;
            Set<?> other = smaller == a ? b : a;
            for (Object e : smaller) {
                if (other.contains(e)) {
                    return false;
                }
            }
            return true;
        }
    }
}
