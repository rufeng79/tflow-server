package com.tflow.app.sys.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.sys.server.dto.SysmRolePermBatchSaveRequest;
import com.tflow.app.sys.server.dto.SysmRolePermCreateRequest;
import com.tflow.app.sys.server.entity.SysmPermission;
import com.tflow.app.sys.server.entity.SysmRolePerm;
import com.tflow.app.sys.server.mapper.SysmPermissionMapper;
import com.tflow.app.sys.server.mapper.SysmRoleMapper;
import com.tflow.app.sys.server.mapper.SysmRolePermMapper;
import com.tflow.app.sys.server.response.SysmRolePermResponse;
import com.tflow.app.sys.server.service.SysmRolePermService;
import com.tflow.app.sys.server.service.SysUserPermissionSnapshotService;
import com.tflow.app.sys.server.support.SysmDataPermCache;
import com.tflow.app.sys.server.support.SystemErrors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 新版「系统管理」角色-权限服务实现 —— docs/API.md §16.9。
 */
@Service
@RequiredArgsConstructor
public class SysmRolePermServiceImpl extends ServiceImpl<SysmRolePermMapper, SysmRolePerm>
        implements SysmRolePermService {

    private final SysmRoleMapper roleMapper;
    private final SysmPermissionMapper permissionMapper;
    private final SysmDataPermCache dataPermCache;
    private final SysUserPermissionSnapshotService snapshotService;

    @Override
    public List<SysmRolePermResponse> listRolePerms(Long roleId) {
        List<SysmRolePerm> relations = baseMapper.selectList(new LambdaQueryWrapper<SysmRolePerm>()
                .eq(SysmRolePerm::getRoleId, roleId)
                .orderByAsc(SysmRolePerm::getId));
        Map<Long, SysmPermission> permMap = getPermMap(relations);
        return relations.stream().map(relation -> toResponse(relation, permMap)).toList();
    }

    @Override
    @Transactional
    public SysmRolePermResponse createRolePerm(SysmRolePermCreateRequest request) {
        SystemErrors.require(request.getRoleId() != null && roleMapper.selectById(request.getRoleId()) != null,
                "ROLE-PERM-400", "system.roleperm.role.notfound");
        SystemErrors.require(request.getPermId() != null && permissionMapper.selectById(request.getPermId()) != null,
                "ROLE-PERM-400", "system.roleperm.perm.notfound");
        SystemErrors.require(!exists(request.getRoleId(), request.getPermId()),
                "ROLE-PERM-409", "system.roleperm.duplicate");

        SysmRolePerm relation = new SysmRolePerm();
        relation.setRoleId(request.getRoleId());
        relation.setPermId(request.getPermId());
        baseMapper.insert(relation);
        // 授权变了 —— 数据权限的「权限点 → 角色」缓存跟着失效
        dataPermCache.evictTenant();
        // 持有该角色的用户，权限快照跟着变
        snapshotService.refreshUsersOfRole(relation.getRoleId());
        return toResponse(relation, getPermMap(List.of(relation)));
    }

    @Override
    @Transactional
    public SysmRolePermResponse deleteRolePerm(Long id) {
        SysmRolePerm relation = baseMapper.selectById(id);
        SystemErrors.require(relation != null, "ROLE-PERM-404", "system.roleperm.notfound");
        baseMapper.deleteById(id);
        dataPermCache.evictTenant();
        snapshotService.refreshUsersOfRole(relation.getRoleId());
        return toResponse(relation, getPermMap(List.of(relation)));
    }

    /**
     * 批量保存角色权限 —— docs/API.md §16.9.4。
     *
     * <p><b>覆盖式同步：</b>{@code permIds} 是保存后该角色应拥有的权限全集，
     * 多余的绑定删掉、缺失的绑定补上；空列表 = 清空。
     *
     * <p><b>为什么删除和新增要在同一个事务里：</b>分成两个事务的话，中途失败
     * 会留下「删了一半」的中间状态 —— 角色的权限被清空。新增和删除必须同生共死。
     */
    @Override
    @Transactional
    public List<SysmRolePermResponse> saveRolePerms(SysmRolePermBatchSaveRequest request) {
        SystemErrors.require(request.getRoleId() != null && roleMapper.selectById(request.getRoleId()) != null,
                "ROLE-PERM-400", "system.roleperm.role.notfound");

        // 去重 + 去掉 null，避免重复提交同一个权限 id 时插出两条绑定
        List<Long> targetPermIds = request.getPermIds() == null
                ? List.of()
                : request.getPermIds().stream()
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList();
        Set<Long> targetPermIdSet = new HashSet<>(targetPermIds);

        // 权限必须都存在
        if (!targetPermIds.isEmpty()) {
            long found = permissionMapper.selectBatchIds(targetPermIds).size();
            SystemErrors.require(found == targetPermIds.size(),
                    "ROLE-PERM-400", "system.roleperm.perm.notfound");
        }

        List<SysmRolePerm> current = baseMapper.selectList(new LambdaQueryWrapper<SysmRolePerm>()
                .eq(SysmRolePerm::getRoleId, request.getRoleId())
                .orderByAsc(SysmRolePerm::getId));
        Set<Long> currentPermIds = new HashSet<>();
        for (SysmRolePerm relation : current) {
            currentPermIds.add(relation.getPermId());
        }

        // 删掉不在目标集合里的绑定
        List<Long> staleIds = current.stream()
                .filter(relation -> !targetPermIdSet.contains(relation.getPermId()))
                .map(SysmRolePerm::getId)
                .toList();
        if (!staleIds.isEmpty()) {
            baseMapper.deleteByIds(staleIds);
        }

        // 补上缺失的绑定
        for (Long permId : targetPermIds) {
            if (currentPermIds.contains(permId)) {
                continue;
            }
            SysmRolePerm relation = new SysmRolePerm();
            relation.setRoleId(request.getRoleId());
            relation.setPermId(permId);
            baseMapper.insert(relation);
        }

        dataPermCache.evictTenant();
        snapshotService.refreshUsersOfRole(request.getRoleId());
        return listRolePerms(request.getRoleId());
    }

    /**
     * 同一角色 + 同一权限只能有一条记录
     */
    private boolean exists(Long roleId, Long permId) {
        return baseMapper.exists(new LambdaQueryWrapper<SysmRolePerm>()
                .eq(SysmRolePerm::getRoleId, roleId)
                .eq(SysmRolePerm::getPermId, permId));
    }

    private Map<Long, SysmPermission> getPermMap(List<SysmRolePerm> relations) {
        List<Long> permIds = relations.stream()
                .map(SysmRolePerm::getPermId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (permIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, SysmPermission> permMap = new HashMap<>();
        for (SysmPermission permission : permissionMapper.selectBatchIds(permIds)) {
            permMap.put(permission.getId(), permission);
        }
        return permMap;
    }

    /**
     * 补齐冗余展示字段：权限标识 / 权限名称 / 权限类型
     */
    private SysmRolePermResponse toResponse(SysmRolePerm relation, Map<Long, SysmPermission> permMap) {
        SysmRolePermResponse response = new SysmRolePermResponse();
        BeanUtils.copyProperties(relation, response);
        SysmPermission permission = permMap.get(relation.getPermId());
        if (permission == null) {
            response.setPermCode("-");
            response.setPermName("-");
            response.setPermType("menu");
        } else {
            response.setPermCode(permission.getPermCode());
            response.setPermName(permission.getPermName());
            response.setPermType(permission.getPermType());
        }
        return response;
    }
}
