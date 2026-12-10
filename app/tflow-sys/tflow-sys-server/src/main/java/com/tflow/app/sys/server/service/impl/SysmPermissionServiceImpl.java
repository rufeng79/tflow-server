package com.tflow.app.sys.server.service.impl;

import com.alibaba.excel.exception.ExcelRuntimeException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.sys.server.support.ExcelSupport;
import com.tflow.app.sys.server.support.ImportCounter;
import com.tflow.app.sys.server.support.SystemErrors;
import com.tflow.function.common.context.TenantContextHolder;
import com.tflow.function.common.support.TenantSupport;
import com.tflow.app.sys.server.dto.SysmPermissionCreateRequest;
import com.tflow.app.sys.server.dto.SysmPermissionDeleteRequest;
import com.tflow.app.sys.server.dto.SysmPermissionUpdateRequest;
import com.tflow.app.sys.server.entity.SysOAuthClient;
import com.tflow.app.sys.server.entity.SysmPermission;
import com.tflow.app.sys.server.entity.SysmRole;
import com.tflow.app.sys.server.entity.SysmRolePerm;
import com.tflow.app.sys.server.mapper.SysmPermissionMapper;
import com.tflow.app.sys.server.mapper.SysmRoleMapper;
import com.tflow.app.sys.server.mapper.SysmRolePermMapper;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmPermissionDeleteResult;
import com.tflow.app.sys.api.dto.PermissionNode;
import com.tflow.app.sys.api.dto.PermissionInfo;
import com.tflow.app.sys.server.service.SysOAuthClientService;
import com.tflow.app.sys.server.service.SysmPermissionService;
import com.tflow.app.sys.server.service.SysUserPermissionSnapshotService;
import com.tflow.app.sys.server.service.SysmUserService;
import com.tflow.function.common.security.UserUtils;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.zone.LocaleZoneContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 新版「系统管理」权限服务实现 —— docs/API.md §16.5。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SysmPermissionServiceImpl extends ServiceImpl<SysmPermissionMapper, SysmPermission> implements SysmPermissionService {

    /**
     * 菜单类型权限
     */
    private static final String PERM_TYPE_MENU = "menu";

    private final SysmUserService userService;
    private final SysmRolePermMapper rolePermMapper;
    private final SysmRoleMapper roleMapper;
    private final SysOAuthClientService oauthClientService;
    private final SysUserPermissionSnapshotService snapshotService;
    private final MessageSource messageSource;

    @Override
    public PageResponse<PermissionInfo> listPermissions(String permName, String permCode, String permType,
                                                                Long clientId, int page, int size) {
        LambdaQueryWrapper<SysmPermission> wrapper = new LambdaQueryWrapper<>();
        if (permName != null && !permName.isBlank()) {
            wrapper.like(SysmPermission::getPermName, permName.trim());
        }
        if (permCode != null && !permCode.isBlank()) {
            wrapper.like(SysmPermission::getPermCode, permCode.trim());
        }
        if (permType != null && !permType.isBlank()) {
            wrapper.eq(SysmPermission::getPermType, permType.trim());
        }
        if (clientId != null) {
            wrapper.eq(SysmPermission::getClientId, clientId);
        }
        wrapper.orderByAsc(SysmPermission::getSort).orderByAsc(SysmPermission::getId);

        Page<SysmPermission> pageResult = baseMapper.selectPage(new Page<>(page, size), wrapper);
        List<PermissionInfo> list = pageResult.getRecords().stream().map(this::toResponse).toList();
        return new PageResponse<>(list, (int) pageResult.getCurrent(), (int) pageResult.getSize(), pageResult.getTotal());
    }

    @Override
    public List<PermissionInfo> listAllPermissions(Long clientId) {
        LambdaQueryWrapper<SysmPermission> wrapper = new LambdaQueryWrapper<SysmPermission>()
                .orderByAsc(SysmPermission::getSort)
                .orderByAsc(SysmPermission::getId);
        if (clientId != null) {
            wrapper.eq(SysmPermission::getClientId, clientId);
        }
        List<SysmPermission> permissions = baseMapper.selectList(wrapper);
        return permissions.stream().map(this::toResponse).toList();
    }

    @Override
    public PermissionInfo getPermission(Long id) {
        SysmPermission permission = baseMapper.selectById(id);
        SystemErrors.require(permission != null, "PERM-404", "system.perm.notfound");
        return toResponse(permission);
    }

    @Override
    @Transactional
    public PermissionInfo createPermission(SysmPermissionCreateRequest request) {
        SystemErrors.require(request.getClientId() != null, "PERM-400", "system.perm.client.required");
        SystemErrors.requireText(request.getPermCode(), "PERM-400", "system.perm.required");
        SystemErrors.requireText(request.getPermName(), "PERM-400", "system.perm.required");
        SystemErrors.requireText(request.getPermType(), "PERM-400", "system.perm.required");
        SystemErrors.requireMaxLength(request.getPermCode(), 100, "PERM-400", "validation.permissioncode.size");
        SystemErrors.requireMaxLength(request.getPermName(), 100, "PERM-400", "validation.permissionname.size");
        SystemErrors.requireMaxLength(request.getPermType(), 20, "PERM-400", "validation.permtype.size");
        SystemErrors.requireMaxLength(request.getIcon(), 100, "PERM-400", "validation.permicon.size");
        SystemErrors.requireMaxLength(request.getComponent(), 255, "PERM-400", "validation.permcomponent.size");
        SystemErrors.requireMaxLength(request.getPath(), 255, "PERM-400", "validation.path.size");
        SystemErrors.requireMaxLength(request.getHttpMethod(), 20, "PERM-400", "validation.permhttpmethod.size");

        SystemErrors.require(countByCode(request.getClientId(), request.getPermCode(), null) == 0,
                "PERM-409", "system.perm.code.exists");
        if (request.getParentId() != null) {
            SysmPermission parent = baseMapper.selectById(request.getParentId());
            SystemErrors.require(parent != null, "PERM-400", "system.perm.parent.notfound");
            // 父菜单必须和子权限在同一个 client 作用域里，否则菜单树挂不上去
            SystemErrors.require(request.getClientId().equals(parent.getClientId()),
                    "PERM-400", "system.perm.parent.clientmismatch");
        }

        SysmPermission permission = new SysmPermission();
        permission.setClientId(request.getClientId());
        permission.setParentId(request.getParentId());
        permission.setIsPlatformOnly(resolveIsPlatformOnlyForCreate(request.getIsPlatformOnly()));
        permission.setPermCode(request.getPermCode().trim());
        permission.setPermName(request.getPermName().trim());
        permission.setPermType(request.getPermType().trim());
        permission.setIcon(request.getIcon());
        permission.setComponent(request.getComponent());
        permission.setPath(request.getPath());
        permission.setHttpMethod(request.getHttpMethod());
        permission.setSort(request.getSort() == null ? 0 : request.getSort());
        baseMapper.insert(permission);
        return toResponse(permission);
    }

    @Override
    @Transactional
    public PermissionInfo updatePermission(Long id, SysmPermissionUpdateRequest request) {
        SysmPermission permission = baseMapper.selectById(id);
        SystemErrors.require(permission != null, "PERM-404", "system.perm.notfound");

        if (request.getPermCode() != null) {
            SystemErrors.requireMaxLength(request.getPermCode(), 100, "PERM-400", "validation.permissioncode.size");
            SystemErrors.require(countByCode(permission.getClientId(), request.getPermCode(), id) == 0,
                    "PERM-409", "system.perm.code.exists");
        }
        if (request.getClientId() != null && !request.getClientId().equals(permission.getClientId())) {
            // 换 client = 把这条权限搬到另一个作用域
            SystemErrors.require(countByCode(request.getClientId(), permission.getPermCode(), id) == 0,
                    "PERM-409", "system.perm.code.exists");
            permission.setClientId(request.getClientId());
        }
        SystemErrors.requireMaxLength(request.getPermName(), 100, "PERM-400", "validation.permissionname.size");
        SystemErrors.requireMaxLength(request.getPermType(), 20, "PERM-400", "validation.permtype.size");
        SystemErrors.requireMaxLength(request.getIcon(), 100, "PERM-400", "validation.permicon.size");
        SystemErrors.requireMaxLength(request.getComponent(), 255, "PERM-400", "validation.permcomponent.size");
        SystemErrors.requireMaxLength(request.getPath(), 255, "PERM-400", "validation.path.size");
        SystemErrors.requireMaxLength(request.getHttpMethod(), 20, "PERM-400", "validation.permhttpmethod.size");

        if (request.hasParentId()) {
            Long parentId = request.getParentId();
            if (parentId != null) {
                // 上级权限不能是自己或自己的下级，否则会形成环
                SystemErrors.require(!getPermissionAndDescendantIds(id).contains(parentId),
                        "PERM-400", "system.perm.parent.invalid");
                SysmPermission parent = baseMapper.selectById(parentId);
                SystemErrors.require(parent != null, "PERM-400", "system.perm.parent.notfound");
                // 父菜单必须和子权限在同一个 client 作用域里，否则菜单树挂不上去
                SystemErrors.require(permission.getClientId().equals(parent.getClientId()),
                        "PERM-400", "system.perm.parent.clientmismatch");
            }
            permission.setParentId(parentId);
        }
        if (request.getPermCode() != null) {
            permission.setPermCode(request.getPermCode().trim());
        }
        applyIsPlatformOnly(permission, request.getIsPlatformOnly());
        if (request.getPermName() != null) {
            permission.setPermName(request.getPermName().trim());
        }
        if (request.getPermType() != null) {
            permission.setPermType(request.getPermType().trim());
        }
        if (request.getIcon() != null) {
            permission.setIcon(request.getIcon());
        }
        if (request.getComponent() != null) {
            permission.setComponent(request.getComponent());
        }
        if (request.getPath() != null) {
            permission.setPath(request.getPath());
        }
        if (request.getHttpMethod() != null) {
            permission.setHttpMethod(request.getHttpMethod());
        }
        if (request.getSort() != null) {
            permission.setSort(request.getSort());
        }

        baseMapper.updateById(permission);
        return toResponse(permission);
    }

    /**
     * 新建权限时的 {@code is_platform_only}。
     *
     * <p>平台超管想标成「仅平台可用」就标；租户管理员不行 ——
     * 租户建的权限本来就只在自己租户内有效，再标成平台专用自相矛盾，
     * 传了 1 直接报错，不给它静默忽略的机会。
     *
     * @param requested 请求里带的值，null 表示没传
     * @return 落库的值
     */
    private Integer resolveIsPlatformOnlyForCreate(Integer requested) {
        if (TenantSupport.isPlatformTenant()) {
            return requested == null ? 0 : requested;
        }
        SystemErrors.require(requested == null || requested == 0,
                "PERM-403", "system.perm.platformonly.forbidden");
        return 0;
    }

    /**
     * 更新权限时的 {@code is_platform_only} —— 只有平台租户能改。
     *
     * <p>这个字段标的是「这条权限是不是平台公共资源」。租户管理员要是能把它从 1 改成 0，
     * 就等于把平台权限「解锁」，再挂到自己的角色上 —— 等于自己给自己提权。
     * 所以非平台调用方只能保持原值：值一样当没改，不一样直接报错。
     *
     * @param requested 请求里带的值，null 表示没传（不改）
     */
    private void applyIsPlatformOnly(SysmPermission permission, Integer requested) {
        if (requested == null) {
            return;
        }
        if (TenantSupport.isPlatformTenant()) {
            permission.setIsPlatformOnly(requested);
            return;
        }
        SystemErrors.require(Objects.equals(requested, permission.getIsPlatformOnly()),
                "PERM-403", "system.perm.platformonly.forbidden");
    }

    @Override
    @Transactional
    public SysmPermissionDeleteResult deletePermissions(SysmPermissionDeleteRequest request) {
        SystemErrors.require(request != null, "PERM-400", "system.perm.ids.required");
        List<Long> rawIds = request.getIds();
        SystemErrors.require(rawIds != null && !rawIds.isEmpty(), "PERM-400", "system.perm.ids.required");

        // 去掉 null 后的请求 id 数（重复 id 也按传入次数算，与前端 mock 一致）
        int requestedCount = 0;
        Set<Long> requestedIds = new LinkedHashSet<>();
        for (Long id : rawIds) {
            if (id == null) {
                continue;
            }
            requestedCount++;
            requestedIds.add(id);
        }
        SystemErrors.require(!requestedIds.isEmpty(), "PERM-400", "system.perm.ids.required");

        // 全有或全无：所有 id 必须都存在
        List<SysmPermission> targets = baseMapper.selectList(new LambdaQueryWrapper<SysmPermission>()
                .in(SysmPermission::getId, requestedIds));
        SystemErrors.require(targets.size() == requestedIds.size(), "PERM-404", "system.perm.notfound");

        boolean cascade = Boolean.TRUE.equals(request.getCascade());
        boolean unbindRoles = Boolean.TRUE.equals(request.getUnbindRoles());

        // 权限树索引：parentId → 子节点 id 列表
        Map<Long, List<Long>> childrenMap = new HashMap<>();
        for (SysmPermission permission : baseMapper.selectList(null)) {
            if (permission.getParentId() != null) {
                childrenMap.computeIfAbsent(permission.getParentId(), k -> new ArrayList<>())
                        .add(permission.getId());
            }
        }

        // 待删集合 = 请求的 id（+ 级联时的全部后代）
        Set<Long> toDelete = new LinkedHashSet<>(requestedIds);
        if (cascade) {
            java.util.Deque<Long> stack = new java.util.ArrayDeque<>(toDelete);
            while (!stack.isEmpty()) {
                List<Long> children = childrenMap.get(stack.pop());
                if (children == null) {
                    continue;
                }
                for (Long child : children) {
                    if (toDelete.add(child)) {
                        stack.push(child);
                    }
                }
            }
        }

        // 还有下级留在外面 → 拒绝（下级也在待删集合里不算）
        for (Long permId : toDelete) {
            List<Long> children = childrenMap.get(permId);
            if (children != null) {
                for (Long child : children) {
                    SystemErrors.require(toDelete.contains(child), "PERM-409", "system.perm.has.child");
                }
            }
        }

        // 已被角色引用 → 拒绝（开了 unbindRoles 才放行）
        if (!unbindRoles) {
            long boundCount = rolePermMapper.selectCount(new LambdaQueryWrapper<SysmRolePerm>()
                    .in(SysmRolePerm::getPermId, toDelete));
            SystemErrors.require(boundCount == 0, "PERM-409", "system.perm.has.role");
        }

        // 先解绑角色，再删权限 —— role_perm.perm_id 没有外键约束，但顺序上先清干净更安全
        if (unbindRoles) {
            // 解绑前先记住受影响的角色：删完之后就查不到这条关系了
            List<Long> affectedRoleIds = rolePermMapper.selectList(new LambdaQueryWrapper<SysmRolePerm>()
                            .in(SysmRolePerm::getPermId, toDelete))
                    .stream()
                    .map(SysmRolePerm::getRoleId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            rolePermMapper.delete(new LambdaQueryWrapper<SysmRolePerm>()
                    .in(SysmRolePerm::getPermId, toDelete));
            // 权限被回收 —— 持有这些角色的用户快照要重算，否则鉴权还认这条权限
            snapshotService.refreshUsersOfRoles(affectedRoleIds);
        }
        baseMapper.delete(new LambdaQueryWrapper<SysmPermission>()
                .in(SysmPermission::getId, toDelete));

        SysmPermissionDeleteResult result = new SysmPermissionDeleteResult();
        result.setRequested(requestedCount);
        result.setDeleted(toDelete.size());
        result.setIds(toDelete.stream().sorted().toList());
        return result;
    }

    @Override
    public List<PermissionNode> getMenuTree(Long userId, Long clientId) {
        if (userId == null) {
            return new ArrayList<>();
        }
        // 角色集合只解析一次：SUPER_ADMIN 判定和「用户拥有的权限」都用它
        Set<Long> ownedRoleIds = getUserRoleIds(userId);
        // 判定的收口在 TenantSupport：先看是不是平台商户，再看有没有 super_admin 角色
        boolean superAdmin = TenantSupport.isSuperAdmin(ownedRoleIds, this::superAdminRoleId);

        // SUPER_ADMIN 不看 role_perm，直接放行本 client 下的全部菜单；
        // 普通用户仍然按授权过滤（没有任何授权就没有菜单）。
        // 权限集合同样走快照 —— 与接口鉴权（checkPermission）同一个数据源，
        // 不会出现「菜单给了、接口 403」的口径差。
        Set<Long> grantedPermIds = null;
        if (!superAdmin) {
            grantedPermIds = snapshotService.getPermIds(userId);
            if (grantedPermIds.isEmpty()) {
                return new ArrayList<>();
            }
        }

        // 菜单按 client 各存一份，必须限定作用域 —— 否则同一份菜单会重复出现多遍
        LambdaQueryWrapper<SysmPermission> wrapper = new LambdaQueryWrapper<SysmPermission>()
                .orderByAsc(SysmPermission::getSort)
                .orderByAsc(SysmPermission::getId);
        if (clientId != null) {
            wrapper.eq(SysmPermission::getClientId, clientId);
        }
        List<SysmPermission> all = baseMapper.selectList(wrapper);
        Map<Long, SysmPermission> byId = new LinkedHashMap<>();
        for (SysmPermission permission : all) {
            byId.put(permission.getId(), permission);
        }

        // 只保留菜单类型；SUPER_ADMIN 全要，其他用户只要被授权的菜单，
        // 再把被授权菜单的父菜单一并带上，否则子菜单会挂不上去
        Set<Long> menuIds = new HashSet<>();
        for (SysmPermission permission : all) {
            if (!PERM_TYPE_MENU.equals(permission.getPermType())) {
                continue;
            }
            if (superAdmin || grantedPermIds.contains(permission.getId())) {
                menuIds.add(permission.getId());
            }
        }
        for (Long permId : new ArrayList<>(menuIds)) {
            SysmPermission current = byId.get(permId);
            int guard = 0;
            while (current != null && current.getParentId() != null && guard++ < 32) {
                SysmPermission parent = byId.get(current.getParentId());
                if (parent == null || !PERM_TYPE_MENU.equals(parent.getPermType())) {
                    break;
                }
                menuIds.add(parent.getId());
                current = parent;
            }
        }

        Map<Long, PermissionNode> nodeMap = new LinkedHashMap<>();
        // 按 all 的顺序（sort 再 id）建节点，保证同级菜单顺序稳定
        for (SysmPermission permission : all) {
            if (!menuIds.contains(permission.getId())) {
                continue;
            }
            PermissionNode node = new PermissionNode();
            BeanUtils.copyProperties(permission, node);
            nodeMap.put(permission.getId(), node);
        }
        List<PermissionNode> roots = new ArrayList<>();
        for (PermissionNode node : nodeMap.values()) {
            PermissionNode parent = nodeMap.get(node.getParentId());
            if (parent == null) {
                roots.add(node);
            } else {
                parent.getChildren().add(node);
            }
        }
        return roots;
    }

    /**
     * {@code super_admin} 的角色 id —— 交给
     * {@link TenantSupport#isSuperAdmin(java.util.Set, java.util.function.Supplier)} 在
     * 「确认是平台商户之后」才调用，非平台商户不会走到这里，也就不必发这条查询。
     *
     * <p>用角色码查而不是取 seed 里写死的 id，将来重排 role id 也不会误判。
     */
    private Long superAdminRoleId() {
        return getRoleIdByCodes(Collections.singletonList(TenantSupport.SUPER_ADMIN_ROLE_CODE))
                .get(TenantSupport.SUPER_ADMIN_ROLE_CODE);
    }

    @Override
    public Set<Long> getUserRoleIds(Long userId) {
        // 走用户权限快照：一次索引查询，不再现算 user_post → post_role + user_extra_role。
        // 快照的过期过滤在 SQL 里做（expire_at IS NULL OR expire_at > NOW()），
        // 语义与原来的「在职岗位 + 未过期直授」一致。
        return snapshotService.getRoleIds(userId);
    }

    @Override
    public Set<Long> getUserPermIds(Long userId) {
        return snapshotService.getPermIds(userId);
    }

    @Override
    public Set<Long> getPermIdsByRoleIds(Set<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return Set.of();
        }
        return rolePermMapper.selectList(new LambdaQueryWrapper<SysmRolePerm>()
                        .in(SysmRolePerm::getRoleId, roleIds))
                .stream()
                .map(SysmRolePerm::getPermId)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
    }

    @Override
    public Map<String, Long> getPermIdByCodes(Long clientId, List<String> permCodes) {
        if (permCodes == null || permCodes.isEmpty()) {
            return Collections.emptyMap();
        }
        LambdaQueryWrapper<SysmPermission> wrapper = new LambdaQueryWrapper<SysmPermission>()
                .in(SysmPermission::getPermCode, permCodes);
        if (clientId != null) {
            wrapper.eq(SysmPermission::getClientId, clientId);
        }
        Map<String, Long> idByCode = new LinkedHashMap<>();
        for (SysmPermission permission : baseMapper.selectList(wrapper)) {
            idByCode.putIfAbsent(permission.getPermCode(), permission.getId());
        }
        return idByCode;
    }

    @Override
    public Map<String, Long> getRoleIdByCodes(List<String> roleCodes) {
        if (roleCodes == null || roleCodes.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Long> idByCode = new LinkedHashMap<>();
        for (SysmRole role : roleMapper.selectList(new LambdaQueryWrapper<SysmRole>()
                .in(SysmRole::getRoleCode, roleCodes))) {
            idByCode.putIfAbsent(role.getRoleCode(), role.getId());
        }
        return idByCode;
    }

    /**
     * 某权限及其全部下级权限的 id（含自身）
     */
    private Set<Long> getPermissionAndDescendantIds(Long permId) {
        List<SysmPermission> permissions = baseMapper.selectList(null);
        Map<Long, List<Long>> childrenMap = new HashMap<>();
        for (SysmPermission permission : permissions) {
            if (permission.getParentId() != null) {
                childrenMap.computeIfAbsent(permission.getParentId(), k -> new ArrayList<>()).add(permission.getId());
            }
        }
        Set<Long> result = new java.util.LinkedHashSet<>();
        java.util.Deque<Long> stack = new java.util.ArrayDeque<>();
        stack.push(permId);
        while (!stack.isEmpty()) {
            Long current = stack.pop();
            if (!result.add(current)) {
                continue;
            }
            List<Long> children = childrenMap.get(current);
            if (children != null) {
                children.forEach(stack::push);
            }
        }
        return result;
    }

    private long countByCode(Long clientId, String permCode, Long excludeId) {
        LambdaQueryWrapper<SysmPermission> wrapper = new LambdaQueryWrapper<SysmPermission>()
                .eq(SysmPermission::getPermCode, permCode);
        if (clientId != null) {
            wrapper.eq(SysmPermission::getClientId, clientId);
        }
        if (excludeId != null) {
            wrapper.ne(SysmPermission::getId, excludeId);
        }
        return baseMapper.selectCount(wrapper);
    }

    private PermissionInfo toResponse(SysmPermission permission) {
        PermissionInfo response = new PermissionInfo();
        BeanUtils.copyProperties(permission, response);
        return response;
    }

    // ─────────────────────────── 导出 / 导入（docs/API.md §16.5.8 ~ §16.5.10） ───────────────────────────

    @Override
    public byte[] exportPermissions(Long clientId) {
        LambdaQueryWrapper<SysmPermission> wrapper = new LambdaQueryWrapper<SysmPermission>()
                .orderByAsc(SysmPermission::getSort)
                .orderByAsc(SysmPermission::getId);
        if (clientId != null) {
            wrapper.eq(SysmPermission::getClientId, clientId);
        }
        List<SysmPermission> permissions = baseMapper.selectList(wrapper);

        // client 主键 → client_id 字符串（导出列「所属客户端」写的是字符串）
        Map<Long, String> clientKeyById = new HashMap<>();
        for (SysOAuthClient client : oauthClientService.list()) {
            clientKeyById.put(client.getId(), client.getClientId());
        }
        Map<Long, String> permCodeById = new HashMap<>();
        for (SysmPermission permission : permissions) {
            permCodeById.put(permission.getId(), permission.getPermCode());
        }

        List<List<Object>> rows = new ArrayList<>();
        rows.add(new ArrayList<>(ExcelSupport.PERMISSIONS.templateHeaders()));
        for (SysmPermission permission : flattenByTree(permissions)) {
            String parentCode = permission.getParentId() == null
                    ? "" : permCodeById.getOrDefault(permission.getParentId(), "");
            rows.add(Arrays.asList(
                    parentCode,
                    nullToEmpty(permission.getPermName()),
                    nullToEmpty(permission.getPermCode()),
                    ExcelSupport.permTypeLabel(permission.getPermType()),
                    clientKeyById.getOrDefault(permission.getClientId(), ""),
                    nullToEmpty(permission.getIcon()),
                    nullToEmpty(permission.getComponent()),
                    nullToEmpty(permission.getPath()),
                    nullToEmpty(permission.getHttpMethod()),
                    permission.getSort() == null ? 0 : permission.getSort(),
                    ExcelSupport.platformOnlyLabel(permission.getIsPlatformOnly())));
        }
        return ExcelSupport.PERMISSIONS.write(rows);
    }

    @Override
    public byte[] getPermissionImportTemplate() {
        // 模板是 classpath 下的静态文件，直接读出来返回
        return ExcelSupport.PERMISSIONS.templateContent();
    }

    @Override
    @Transactional
    public SysmImportResult importPermissions(MultipartFile file, boolean overwriteExisting) {
        SystemErrors.require(file != null && !file.isEmpty(),
                "PERM-400", "system.perm.import.file.required");
        String filename = file.getOriginalFilename();
        SystemErrors.require(filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".xlsx"),
                "PERM-400", "system.perm.import.file.required");

        List<ExcelSupport.SheetRow> sheetRows;
        try (InputStream in = file.getInputStream()) {
            sheetRows = ExcelSupport.PERMISSIONS.read(in);
        } catch (IOException | ExcelRuntimeException e) {
            // EasyExcel 的异常都在 ExcelRuntimeException 下面，这里统一收口
            log.warn("解析菜单导入文件失败: {}", filename, e);
            throw SystemErrors.of("PERM-400", "system.perm.import.file.invalid");
        }
        SystemErrors.require(!sheetRows.isEmpty(), "PERM-400", "system.perm.import.file.invalid");
        // 表头不对就没法继续解析（列对不上），整份拒绝
        if (!ExcelSupport.PERMISSIONS.isTemplateHeader(sheetRows.get(0))) {
            throw SystemErrors.of("PERM-400", headerErrorMessage());
        }

        ImportCounter counter = new ImportCounter();

        // client_id 字符串 ↔ client
        Map<String, SysOAuthClient> clientByKey = new LinkedHashMap<>();
        for (SysOAuthClient client : oauthClientService.list()) {
            clientByKey.put(client.getClientId(), client);
        }

        // ── 1. 字段级校验
        List<ImportRow> rows = new ArrayList<>();
        for (ExcelSupport.SheetRow sheetRow : sheetRows) {
            if (sheetRow.rowNumber() <= 1 || sheetRow.isBlank()) {
                continue;
            }
            ImportRow row = parseImportRow(sheetRow, clientByKey);
            if (!row.reasons().isEmpty()) {
                counter.fail(sheetRow.rowNumber(), row.permCode(), row.reasons());
                continue;
            }
            rows.add(row);
        }

        // ── 2. 文件内 (client, permCode) 重复
        Map<String, Integer> firstRowByKey = new LinkedHashMap<>();
        List<ImportRow> validRows = new ArrayList<>();
        for (ImportRow row : rows) {
            Integer firstRow = firstRowByKey.putIfAbsent(row.key(), row.rowNumber());
            if (firstRow != null) {
                counter.fail(row.rowNumber(), row.permCode(),
                        // 行号传 String：传 Integer 会被 MessageFormat 加千分位（1000 -> 1,000）
                        msg("system.perm.import.err.duplicate", String.valueOf(firstRow)));
                continue;
            }
            validRows.add(row);
        }

        // ── 3. 库里的权限：(client, permCode) → 权限
        List<SysmPermission> existingPermissions = baseMapper.selectList(null);
        Map<String, SysmPermission> existingByKey = new LinkedHashMap<>();
        // 类型索引：库里的 + 本批的 —— 判断上级是不是菜单要用
        Map<String, String> typeByKey = new HashMap<>();
        for (SysmPermission permission : existingPermissions) {
            String key = permissionKey(permission.getClientId(), permission.getPermCode());
            existingByKey.putIfAbsent(key, permission);
            typeByKey.put(key, permission.getPermType());
        }
        Map<String, ImportRow> rowByKey = new LinkedHashMap<>();
        for (ImportRow row : validRows) {
            rowByKey.putIfAbsent(row.key(), row);
            typeByKey.put(row.key(), row.permType());
        }

        // ── 4. 上级权限必须走得通：存在 + 是菜单 + 同一个 client
        Set<String> resolvable = resolvableKeys(validRows, existingByKey, typeByKey);

        // 先按「权限标识是否已存在」分流：已存在且不覆盖的整条跳过（不该再报行级错误，
        // 否则同一条既算 skipped 又出现在 failed 里）
        List<ImportRow> newRows = new ArrayList<>();
        List<ImportRow> overwriteRows = new ArrayList<>();
        for (ImportRow row : validRows) {
            if (!resolvable.contains(row.key())) {
                counter.fail(row.rowNumber(), row.permCode(),
                        unresolvedReason(row, rowByKey, existingByKey, typeByKey));
                continue;
            }
            if (existingByKey.containsKey(row.key())) {
                overwriteRows.add(row);
            } else {
                newRows.add(row);
            }
        }

        // ── 5. 新建：先插上级菜单再插下级（上级可能写在后面，甚至也在本批里）
        Map<String, Long> newIdByKey = new LinkedHashMap<>();
        // 当前的父子关系：权限 id → 上级权限 id，用来判「上级是自己的下级」
        Map<Long, Long> parentById = new HashMap<>();
        for (SysmPermission permission : existingPermissions) {
            parentById.put(permission.getId(), permission.getParentId());
        }
        List<ImportRow> pending = new ArrayList<>(newRows);
        while (!pending.isEmpty()) {
            boolean progressed = false;
            Iterator<ImportRow> iterator = pending.iterator();
            while (iterator.hasNext()) {
                ImportRow row = iterator.next();
                Long parentId = null;
                if (!row.parentPermCode().isEmpty()) {
                    parentId = resolveParentId(row, existingByKey, newIdByKey);
                    if (parentId == null) {
                        // 上级是本批里还没插入的另一行 —— 等它插完再回来处理本行
                        continue;
                    }
                }
                SysmPermission permission = new SysmPermission();
                permission.setClientId(row.clientId());
                permission.setParentId(parentId);
                permission.setPermCode(row.permCode());
                permission.setPermName(row.permName());
                permission.setPermType(row.permType());
                permission.setIcon(emptyToNull(row.icon()));
                permission.setComponent(emptyToNull(row.component()));
                permission.setPath(emptyToNull(row.path()));
                permission.setHttpMethod(emptyToNull(row.httpMethod()));
                permission.setSort(row.sort());
                // 空的按「否」处理 —— 只有平台商户能在文件里指定这一列
                permission.setIsPlatformOnly(row.isPlatformOnly() == null ? 0 : row.isPlatformOnly());
                baseMapper.insert(permission);
                newIdByKey.put(row.key(), permission.getId());
                parentById.put(permission.getId(), parentId);
                counter.imported();
                iterator.remove();
                progressed = true;
            }
            if (!progressed) {
                break;
            }
        }
        // 剩下的都是上级成环（A 的上级是 B、B 的上级是 A）
        for (ImportRow row : pending) {
            counter.fail(row.rowNumber(), row.permCode(),
                    msg("system.perm.import.err.parent.cycle"));
        }

        // ── 6. 覆盖已存在的权限
        if (!overwriteExisting) {
            // 不覆盖：已存在的权限标识整条跳过
            for (int i = 0; i < overwriteRows.size(); i++) {
                counter.skipped();
            }
        } else {
            // 先算出每条打算挂到哪，再一起判环 —— 否则顺序会影响结果
            Map<ImportRow, Long> newParentByRow = new LinkedHashMap<>();
            for (ImportRow row : overwriteRows) {
                Long parentId = null;
                if (!row.parentPermCode().isEmpty()) {
                    parentId = resolveParentId(row, existingByKey, newIdByKey);
                    if (parentId == null) {
                        // 上级是本批里没能建出来的权限
                        counter.fail(row.rowNumber(), row.permCode(),
                                msg("system.perm.import.err.parent.cycle"));
                        continue;
                    }
                }
                newParentByRow.put(row, parentId);
            }
            Map<Long, Long> tentative = new HashMap<>(parentById);
            for (Map.Entry<ImportRow, Long> entry : newParentByRow.entrySet()) {
                tentative.put(existingByKey.get(entry.getKey().key()).getId(), entry.getValue());
            }
            for (Map.Entry<ImportRow, Long> entry : newParentByRow.entrySet()) {
                ImportRow row = entry.getKey();
                Long parentId = entry.getValue();
                SysmPermission permission = existingByKey.get(row.key());
                if (createsCycle(tentative, permission.getId(), parentId)) {
                    counter.fail(row.rowNumber(), row.permCode(),
                            msg("system.perm.import.err.parent.cycle"));
                    continue;
                }
                LambdaUpdateWrapper<SysmPermission> update = new LambdaUpdateWrapper<SysmPermission>()
                        .eq(SysmPermission::getId, permission.getId())
                        .set(SysmPermission::getParentId, parentId)
                        .set(SysmPermission::getPermName, row.permName())
                        .set(SysmPermission::getPermType, row.permType())
                        .set(SysmPermission::getIcon, emptyToNull(row.icon()))
                        .set(SysmPermission::getComponent, emptyToNull(row.component()))
                        .set(SysmPermission::getPath, emptyToNull(row.path()))
                        .set(SysmPermission::getHttpMethod, emptyToNull(row.httpMethod()))
                        .set(SysmPermission::getSort, row.sort());
                // 「是否仅平台可用」只有平台商户能改 —— 别的租户连这一列都不该碰，
                // 覆盖时干脆不写这个字段，保持原值（否则就成了绕过更新接口的改字段口子）
                if (TenantSupport.isPlatformTenant()) {
                    update.set(SysmPermission::getIsPlatformOnly,
                            row.isPlatformOnly() == null ? 0 : row.isPlatformOnly());
                }
                baseMapper.update(null, update);
                parentById.put(permission.getId(), parentId);
                counter.overwritten();
            }
        }

        return counter.toResult();
    }

    /**
     * 这个 client 是不是当前商户自己的。
     *
     * <p>导入权限只认当前商户的 client —— 别的商户（包括平台共享的那些）
     * 的 client 对应的权限，导入时整行算错误。
     *
     * <p>「当前商户」取请求上的租户上下文（管理端切租户时就是正在操作的那个租户），
     * 上下文没有就退回 token 里的租户。
     */
    private boolean isOwnClient(SysOAuthClient client) {
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            tenantId = UserUtils.currentTenantId();
        }
        return tenantId != null && tenantId.equals(client.getTenantId());
    }

    /**
     * 解析并校验一行 —— 字段级错误收集到 {@code reasons}，不抛异常。
     */
    private ImportRow parseImportRow(ExcelSupport.SheetRow sheetRow, Map<String, SysOAuthClient> clientByKey) {
        List<String> reasons = new ArrayList<>();
        String parentPermCode = sheetRow.cell(0);
        String permName = sheetRow.cell(1);
        String permCode = sheetRow.cell(2);
        String permTypeRaw = sheetRow.cell(3);
        String clientKey = sheetRow.cell(4);
        String icon = sheetRow.cell(5);
        String component = sheetRow.cell(6);
        String path = sheetRow.cell(7);
        String httpMethod = sheetRow.cell(8);
        String sortRaw = sheetRow.cell(9);
        String platformOnlyRaw = sheetRow.cell(10);

        if (permName.isEmpty()) {
            reasons.add(msg("system.perm.import.err.name.required"));
        }
        if (permCode.isEmpty()) {
            reasons.add(msg("system.perm.import.err.code.required"));
        }
        String permType = ExcelSupport.normalizePermType(permTypeRaw);
        if (permType == null) {
            reasons.add(msg("system.perm.import.err.type.invalid"));
        }
        Long clientId = null;
        if (clientKey.isEmpty()) {
            reasons.add(msg("system.perm.import.err.client.required"));
        } else {
            SysOAuthClient client = clientByKey.get(clientKey);
            if (client == null) {
                reasons.add(msg("system.perm.import.err.client.notfound", clientKey));
            } else if (!isOwnClient(client)) {
                // 只能导入当前商户自己的 client 对应的权限 —— 别的商户的 client 一律算错误
                reasons.add(msg("system.perm.import.err.client.notown", clientKey));
            } else {
                clientId = client.getId();
            }
        }
        int sort = 0;
        if (!sortRaw.isEmpty()) {
            try {
                sort = Integer.parseInt(sortRaw);
            } catch (NumberFormatException e) {
                reasons.add(msg("system.perm.import.err.sort.invalid"));
            }
        }
        // 「是否仅平台可用」只有平台商户能指定 —— 别的租户填了这一列，整行算错误
        Integer isPlatformOnly = null;
        if (!platformOnlyRaw.isEmpty()) {
            if (!TenantSupport.isPlatformTenant()) {
                reasons.add(msg("system.perm.import.err.platformonly.forbidden"));
            } else {
                isPlatformOnly = ExcelSupport.normalizePlatformOnly(platformOnlyRaw);
                if (isPlatformOnly == null) {
                    reasons.add(msg("system.perm.import.err.platformonly.invalid"));
                }
            }
        }
        return new ImportRow(sheetRow.rowNumber(), parentPermCode, permName, permCode,
                permType == null ? "" : permType, clientId == null ? 0L : clientId, clientKey,
                icon, component, path, httpMethod, sort, isPlatformOnly, reasons);
    }

    /**
     * 算出本批里「父链走得通」的权限。
     *
     * <p>走得通 = 上级为空（顶级）/ 上级在库里且是菜单 / 上级在本批里、也是菜单、且它自己走得通。
     * 用不动点迭代求解，所以上级菜单写在后面、甚至多层嵌套都能正确判定。
     */
    private Set<String> resolvableKeys(List<ImportRow> rows, Map<String, SysmPermission> existingByKey,
                                       Map<String, String> typeByKey) {
        Set<String> resolvable = new HashSet<>();
        boolean changed = true;
        while (changed) {
            changed = false;
            for (ImportRow row : rows) {
                if (resolvable.contains(row.key())) {
                    continue;
                }
                if (row.parentPermCode().isEmpty()) {
                    resolvable.add(row.key());
                    changed = true;
                    continue;
                }
                String parentKey = permissionKey(row.clientId(), row.parentPermCode());
                String parentType = typeByKey.get(parentKey);
                // 上级哪都没有 / 上级不是菜单 —— 都走不通
                if (parentType == null || !PERM_TYPE_MENU.equals(parentType)) {
                    continue;
                }
                if (existingByKey.containsKey(parentKey) || resolvable.contains(parentKey)) {
                    resolvable.add(row.key());
                    changed = true;
                }
            }
        }
        return resolvable;
    }

    /**
     * 给「父链走不通」的行一个准确的原因。
     *
     * <p>区分三种情况：上级哪都没有 / 上级不是菜单 / 上级成环。
     */
    private String unresolvedReason(ImportRow row, Map<String, ImportRow> rowByKey,
                                    Map<String, SysmPermission> existingByKey, Map<String, String> typeByKey) {
        Set<String> visited = new HashSet<>();
        ImportRow current = row;
        while (current != null && visited.add(current.key())) {
            String parentCode = current.parentPermCode();
            if (parentCode.isEmpty()) {
                return msg("system.perm.import.err.parent.notfound", parentCode);
            }
            if (parentCode.equals(current.permCode())) {
                return msg("system.perm.import.err.parent.self");
            }
            String parentKey = permissionKey(current.clientId(), parentCode);
            String parentType = typeByKey.get(parentKey);
            if (parentType == null) {
                // 上级权限哪都没有（不在库里也不在本批里）
                return msg("system.perm.import.err.parent.notfound", parentCode);
            }
            if (!PERM_TYPE_MENU.equals(parentType)) {
                return msg("system.perm.import.err.parent.notmenu", parentCode);
            }
            // 上级是菜单，但它自己那一行没导进来 —— 继续往上找真正的原因
            current = rowByKey.get(parentKey);
            if (current == null) {
                // 上级在库里且是菜单 —— 那它应该走得通，兜底
                return msg("system.perm.import.err.parent.notfound", parentCode);
            }
        }
        // 绕回来了 —— 父链成环
        return msg("system.perm.import.err.parent.cycle");
    }

    /**
     * 解析上级权限 id。
     *
     * @return {@code null} 表示上级权限是本批里还没插入的行，需要延后处理
     */
    private Long resolveParentId(ImportRow row, Map<String, SysmPermission> existingByKey,
                                 Map<String, Long> newIdByKey) {
        if (row.parentPermCode().isEmpty()) {
            return null;
        }
        String parentKey = permissionKey(row.clientId(), row.parentPermCode());
        SysmPermission existing = existingByKey.get(parentKey);
        if (existing != null) {
            return existing.getId();
        }
        return newIdByKey.get(parentKey);
    }

    /**
     * 上级权限是否会把权限挂到自己的子孙节点下（成环）。
     */
    private boolean createsCycle(Map<Long, Long> parentById, Long permId, Long parentId) {
        if (parentId == null) {
            return false;
        }
        Long current = parentId;
        int guard = 0;
        while (current != null && guard++ < 64) {
            if (current.equals(permId)) {
                return true;
            }
            current = parentById.get(current);
        }
        return false;
    }

    /**
     * 权限的唯一键 —— 同一个 client 下 permCode 唯一。
     */
    private static String permissionKey(Long clientId, String permCode) {
        return clientId + ":" + permCode;
    }

    /**
     * 把权限列表拍成「父在前、子在后」的树序（导出用）。
     *
     * <p>父权限不存在的脏数据当作顶级；成环的权限排在最后，避免导出时丢数据。
     */
    private List<SysmPermission> flattenByTree(List<SysmPermission> permissions) {
        Map<Long, SysmPermission> byId = new LinkedHashMap<>();
        for (SysmPermission permission : permissions) {
            byId.put(permission.getId(), permission);
        }
        Map<Long, List<SysmPermission>> childrenMap = new HashMap<>();
        List<SysmPermission> roots = new ArrayList<>();
        for (SysmPermission permission : permissions) {
            Long parentId = permission.getParentId();
            if (parentId == null || !byId.containsKey(parentId)) {
                roots.add(permission);
            } else {
                childrenMap.computeIfAbsent(parentId, k -> new ArrayList<>()).add(permission);
            }
        }
        List<SysmPermission> ordered = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        for (SysmPermission root : roots) {
            collectPermission(root, childrenMap, ordered, visited);
        }
        // 剩下的（成环的）排在最后，别丢数据
        for (SysmPermission permission : permissions) {
            if (visited.add(permission.getId())) {
                ordered.add(permission);
            }
        }
        return ordered;
    }

    private void collectPermission(SysmPermission permission, Map<Long, List<SysmPermission>> childrenMap,
                                   List<SysmPermission> ordered, Set<Long> visited) {
        if (!visited.add(permission.getId())) {
            return;
        }
        ordered.add(permission);
        for (SysmPermission child : childrenMap.getOrDefault(permission.getId(), List.of())) {
            collectPermission(child, childrenMap, ordered, visited);
        }
    }

    /**
     * 表头不对时的提示 —— 文案里带上「应该是什么样」的列名。
     */
    private String headerErrorMessage() {
        String expected = ExcelSupport.PERMISSIONS.headerHint();
        Locale locale = LocaleZoneContext.getLocale();
        if (locale == null) {
            locale = Locale.getDefault();
        }
        return messageSource.getMessage("system.perm.import.header.invalid",
                new Object[]{expected}, "表头不正确，应为：" + expected, locale);
    }

    /**
     * 取 i18n 文案 —— 行级错误原因直接进响应体，不走 errorMessage。
     */
    private String msg(String key, Object... args) {
        Locale locale = LocaleZoneContext.getLocale();
        if (locale == null) {
            locale = Locale.getDefault();
        }
        return messageSource.getMessage(key, args, key, locale);
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    /**
     * 导入文件里的一行。
     *
     * @param reasons 字段级错误；非空表示这一行不合格
     */
    private record ImportRow(int rowNumber, String parentPermCode, String permName, String permCode,
                             String permType, Long clientId, String clientKey, String icon, String component,
                             String path, String httpMethod, int sort, Integer isPlatformOnly,
                             List<String> reasons) {

        /**
         * 权限唯一键 —— 同一个 client 下 permCode 唯一。
         */
        String key() {
            return permissionKey(clientId, permCode);
        }
    }
}
