package com.tflow.app.sys.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.sys.api.dto.DataScopeType;
import com.tflow.app.sys.server.dto.SysmPostRoleCreateRequest;
import com.tflow.app.sys.server.dto.SysmPostRoleUpdateRequest;
import com.tflow.app.sys.server.entity.SysmPostRole;
import com.tflow.app.sys.server.entity.SysmRole;
import com.tflow.app.sys.server.mapper.SysmPostMapper;
import com.tflow.app.sys.server.mapper.SysmPostRoleMapper;
import com.tflow.app.sys.server.mapper.SysmRoleMapper;
import com.tflow.app.sys.server.response.SysmPostRoleResponse;
import com.tflow.app.sys.server.service.SysmPostRoleService;
import com.tflow.app.sys.server.service.SysUserPermissionSnapshotService;
import com.tflow.app.sys.server.support.DataScopeFields;
import com.tflow.app.sys.server.support.SystemErrors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 新版「系统管理」岗位-角色服务实现 —— docs/API.md §16.7。
 */
@Service
@RequiredArgsConstructor
public class SysmPostRoleServiceImpl extends ServiceImpl<SysmPostRoleMapper, SysmPostRole>
        implements SysmPostRoleService {

    private final SysmPostMapper postMapper;
    private final SysmRoleMapper roleMapper;
    private final SysUserPermissionSnapshotService snapshotService;

    @Override
    public List<SysmPostRoleResponse> listPostRoles(Long postId) {
        List<SysmPostRole> relations = baseMapper.selectList(new LambdaQueryWrapper<SysmPostRole>()
                .eq(SysmPostRole::getPostId, postId)
                .orderByAsc(SysmPostRole::getId));
        Map<Long, SysmRole> roleMap = getRoleMap(relations);
        return relations.stream().map(relation -> toResponse(relation, roleMap)).toList();
    }

    @Override
    @Transactional
    public SysmPostRoleResponse createPostRole(SysmPostRoleCreateRequest request) {
        SystemErrors.require(request.getPostId() != null && postMapper.selectById(request.getPostId()) != null,
                "POST-ROLE-400", "system.postrole.post.notfound");
        SystemErrors.require(request.getRoleId() != null && roleMapper.selectById(request.getRoleId()) != null,
                "POST-ROLE-400", "system.postrole.role.notfound");
        SystemErrors.require(!exists(request.getPostId(), request.getRoleId()),
                "POST-ROLE-409", "system.postrole.duplicate");

        // 不传范围按 SELF，与表默认值保持一致
        String scope = isBlank(request.getDataScope())
                ? DataScopeType.DEFAULT.name()
                : requireScope(request.getDataScope());

        SysmPostRole relation = new SysmPostRole();
        relation.setPostId(request.getPostId());
        relation.setRoleId(request.getRoleId());
        relation.setDataScope(scope);
        relation.setDataScopeDepts(DataScopeFields.toDeptsColumn(request.getDataScopeDeptIds()));
        baseMapper.insert(relation);
        // 岗位多了一个角色 —— 该岗位上的在职用户权限集合变了
        snapshotService.refreshUsersOfPost(relation.getPostId());
        return toResponse(relation, getRoleMap(List.of(relation)));
    }

    @Override
    @Transactional
    public SysmPostRoleResponse updatePostRole(Long id, SysmPostRoleUpdateRequest request) {
        SysmPostRole relation = baseMapper.selectById(id);
        SystemErrors.require(relation != null, "POST-ROLE-404", "system.postrole.notfound");

        String scope = requireScope(request.getDataScope());
        relation.setDataScope(scope);
        relation.setDataScopeDepts(DataScopeFields.toDeptsColumn(request.getDataScopeDeptIds()));
        baseMapper.updateById(relation);
        // 只改数据范围不影响权限集合，但统一刷新一次成本极低（一条索引查询 + 覆盖写）
        snapshotService.refreshUsersOfPost(relation.getPostId());
        return toResponse(relation, getRoleMap(List.of(relation)));
    }

    @Override
    @Transactional
    public SysmPostRoleResponse deletePostRole(Long id) {
        SysmPostRole relation = baseMapper.selectById(id);
        SystemErrors.require(relation != null, "POST-ROLE-404", "system.postrole.notfound");
        baseMapper.deleteById(id);
        snapshotService.refreshUsersOfPost(relation.getPostId());
        return toResponse(relation, getRoleMap(List.of(relation)));
    }

    /**
     * 同一岗位 + 同一角色只能有一条记录
     */
    private boolean exists(Long postId, Long roleId) {
        return baseMapper.exists(new LambdaQueryWrapper<SysmPostRole>()
                .eq(SysmPostRole::getPostId, postId)
                .eq(SysmPostRole::getRoleId, roleId));
    }

    /**
     * 校验范围取值合法，返回枚举名
     */
    private String requireScope(String raw) {
        String scope = DataScopeFields.normalizeScope(raw);
        SystemErrors.require(scope != null, "POST-ROLE-400", "system.postrole.scope.invalid");
        return scope;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private Map<Long, SysmRole> getRoleMap(List<SysmPostRole> relations) {
        List<Long> roleIds = relations.stream()
                .map(SysmPostRole::getRoleId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (roleIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, SysmRole> roleMap = new HashMap<>();
        for (SysmRole role : roleMapper.selectBatchIds(roleIds)) {
            roleMap.put(role.getId(), role);
        }
        return roleMap;
    }

    /**
     * 补齐冗余展示字段：角色名称 / 角色编码 / 角色备注，以及范围里的部门 id
     */
    private SysmPostRoleResponse toResponse(SysmPostRole relation, Map<Long, SysmRole> roleMap) {
        SysmPostRoleResponse response = new SysmPostRoleResponse();
        BeanUtils.copyProperties(relation, response);
        response.setDataScopeDeptIds(DataScopeFields.fromDeptsColumn(relation.getDataScopeDepts()));
        SysmRole role = roleMap.get(relation.getRoleId());
        if (role == null) {
            response.setRoleName("-");
            response.setRoleCode("-");
            response.setRemark("");
        } else {
            response.setRoleName(role.getRoleName());
            response.setRoleCode(role.getRoleCode());
            response.setRemark(role.getRemark() == null ? "" : role.getRemark());
        }
        return response;
    }
}
