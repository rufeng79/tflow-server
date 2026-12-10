package com.tflow.app.sys.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.sys.server.dto.SysmUserExtraRoleCreateRequest;
import com.tflow.app.sys.server.dto.SysmUserExtraRoleUpdateRequest;
import com.tflow.app.sys.server.entity.SysmPost;
import com.tflow.app.sys.server.entity.SysmRole;
import com.tflow.app.sys.server.entity.SysmUserExtraRole;
import com.tflow.app.sys.server.entity.SysmUserPost;
import com.tflow.app.sys.server.mapper.SysmPostMapper;
import com.tflow.app.sys.server.mapper.SysmRoleMapper;
import com.tflow.app.sys.server.mapper.SysmUserExtraRoleMapper;
import com.tflow.app.sys.server.mapper.SysmUserMapper;
import com.tflow.app.sys.server.mapper.SysmUserPostMapper;
import com.tflow.app.sys.server.response.SysmUserExtraRoleResponse;
import com.tflow.app.sys.server.service.SysmUserExtraRoleService;
import com.tflow.app.sys.server.service.SysUserPermissionSnapshotService;
import com.tflow.app.sys.server.support.DataScopeFields;
import com.tflow.app.sys.server.support.SystemErrors;
import com.tflow.app.sys.server.support.UserRedundantRefresher;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 新版「系统管理」用户-额外角色服务实现 —— docs/API.md §16.8。
 *
 * <p>额外角色挂在具体岗位上：给用户加角色时要选「在哪个岗位上加」，
 * 这样同一个人在不同岗位上可以拿到不同的角色与数据范围。
 */
@Service
@RequiredArgsConstructor
public class SysmUserExtraRoleServiceImpl extends ServiceImpl<SysmUserExtraRoleMapper, SysmUserExtraRole>
        implements SysmUserExtraRoleService {

    private final SysmUserMapper userMapper;
    private final SysmRoleMapper roleMapper;
    private final SysmPostMapper postMapper;
    private final SysmUserPostMapper userPostMapper;
    private final UserRedundantRefresher redundantRefresher;
    private final SysUserPermissionSnapshotService snapshotService;

    @Override
    public List<SysmUserExtraRoleResponse> listUserExtraRoles(Long userId) {
        List<SysmUserExtraRole> relations = baseMapper.selectList(new LambdaQueryWrapper<SysmUserExtraRole>()
                .eq(SysmUserExtraRole::getUserId, userId)
                .orderByAsc(SysmUserExtraRole::getId));
        Map<Long, SysmRole> roleMap = getRoleMap(relations);
        Map<Long, SysmPost> postMap = getPostMap(relations);
        return relations.stream().map(relation -> toResponse(relation, roleMap, postMap)).toList();
    }

    @Override
    @Transactional
    public SysmUserExtraRoleResponse createUserExtraRole(SysmUserExtraRoleCreateRequest request) {
        SystemErrors.require(request.getUserId() != null && userMapper.selectById(request.getUserId()) != null,
                "USER-EXTRA-ROLE-400", "system.userextrarole.user.notfound");
        SystemErrors.require(request.getRoleId() != null && roleMapper.selectById(request.getRoleId()) != null,
                "USER-EXTRA-ROLE-400", "system.userextrarole.role.notfound");
        SystemErrors.require(request.getPostId() != null,
                "USER-EXTRA-ROLE-400", "system.userextrarole.post.required");
        requireOwnedPost(request.getUserId(), request.getPostId());
        SystemErrors.require(!exists(request.getUserId(), request.getPostId(), request.getRoleId(), null),
                "USER-EXTRA-ROLE-409", "system.userextrarole.duplicate");

        SysmUserExtraRole relation = new SysmUserExtraRole();
        relation.setUserId(request.getUserId());
        relation.setPostId(request.getPostId());
        relation.setRoleId(request.getRoleId());
        // 不传范围表示不覆盖：沿用该角色在 post_role 上的配置
        if (!isBlank(request.getDataScope())) {
            relation.setDataScope(requireScope(request.getDataScope()));
            relation.setDataScopeDepts(DataScopeFields.toDeptsColumn(request.getDataScopeDeptIds()));
        }
        relation.setExpireAt(request.getExpireAt());
        baseMapper.insert(relation);
        // 冗余列：用户表里的额外角色 id list
        redundantRefresher.refreshUser(relation.getUserId());
        // 额外角色直接进快照（带过期时间），撤销 / 改绑都要重算
        snapshotService.refreshUser(relation.getUserId());
        return toResponse(relation, getRoleMap(List.of(relation)), getPostMap(List.of(relation)));
    }

    @Override
    @Transactional
    public SysmUserExtraRoleResponse updateUserExtraRole(Long id, SysmUserExtraRoleUpdateRequest request) {
        SysmUserExtraRole relation = baseMapper.selectById(id);
        SystemErrors.require(relation != null, "USER-EXTRA-ROLE-404", "system.userextrarole.notfound");

        if (request.hasPostId()) {
            SystemErrors.require(request.getPostId() != null,
                    "USER-EXTRA-ROLE-400", "system.userextrarole.post.required");
            requireOwnedPost(relation.getUserId(), request.getPostId());
            SystemErrors.require(!exists(relation.getUserId(), request.getPostId(), relation.getRoleId(), id),
                    "USER-EXTRA-ROLE-409", "system.userextrarole.duplicate");
            relation.setPostId(request.getPostId());
        }

        if (request.hasDataScope()) {
            if (isBlank(request.getDataScope())) {
                // 显式传 null / 空串：取消覆盖，回到岗位配置
                relation.setDataScope(null);
                relation.setDataScopeDepts(null);
            } else {
                relation.setDataScope(requireScope(request.getDataScope()));
                relation.setDataScopeDepts(DataScopeFields.toDeptsColumn(request.getDataScopeDeptIds()));
            }
        } else if (request.hasDataScopeDeptIds()) {
            // 只改部门：范围本身不动
            relation.setDataScopeDepts(DataScopeFields.toDeptsColumn(request.getDataScopeDeptIds()));
        }

        if (request.hasExpireAt()) {
            // 传 null 表示永久有效
            relation.setExpireAt(request.getExpireAt());
        }
        baseMapper.updateById(relation);
        redundantRefresher.refreshUser(relation.getUserId());
        // 额外角色直接进快照（带过期时间），撤销 / 改绑都要重算
        snapshotService.refreshUser(relation.getUserId());
        return toResponse(relation, getRoleMap(List.of(relation)), getPostMap(List.of(relation)));
    }

    @Override
    @Transactional
    public SysmUserExtraRoleResponse deleteUserExtraRole(Long id) {
        SysmUserExtraRole relation = baseMapper.selectById(id);
        SystemErrors.require(relation != null, "USER-EXTRA-ROLE-404", "system.userextrarole.notfound");
        baseMapper.deleteById(id);
        redundantRefresher.refreshUser(relation.getUserId());
        // 额外角色直接进快照（带过期时间），撤销 / 改绑都要重算
        snapshotService.refreshUser(relation.getUserId());
        return toResponse(relation, getRoleMap(List.of(relation)), getPostMap(List.of(relation)));
    }

    /**
     * 岗位必须是该用户名下在职的岗位 —— 不允许把角色挂到别人的岗位上
     */
    private void requireOwnedPost(Long userId, Long postId) {
        boolean owned = userPostMapper.exists(new LambdaQueryWrapper<SysmUserPost>()
                .eq(SysmUserPost::getUserId, userId)
                .eq(SysmUserPost::getPostId, postId)
                .eq(SysmUserPost::getStatus, 1));
        SystemErrors.require(owned, "USER-EXTRA-ROLE-400", "system.userextrarole.post.notowned");
    }

    /**
     * 同一用户 + 同一岗位 + 同一角色只能有一条记录
     */
    private boolean exists(Long userId, Long postId, Long roleId, Long excludeId) {
        return baseMapper.exists(new LambdaQueryWrapper<SysmUserExtraRole>()
                .eq(SysmUserExtraRole::getUserId, userId)
                .eq(SysmUserExtraRole::getPostId, postId)
                .eq(SysmUserExtraRole::getRoleId, roleId)
                .ne(excludeId != null, SysmUserExtraRole::getId, excludeId));
    }

    /**
     * 校验范围取值合法，返回枚举名
     */
    private String requireScope(String raw) {
        String scope = DataScopeFields.normalizeScope(raw);
        SystemErrors.require(scope != null, "USER-EXTRA-ROLE-400", "system.userextrarole.scope.invalid");
        return scope;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private Map<Long, SysmRole> getRoleMap(List<SysmUserExtraRole> relations) {
        List<Long> roleIds = relations.stream()
                .map(SysmUserExtraRole::getRoleId)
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

    private Map<Long, SysmPost> getPostMap(List<SysmUserExtraRole> relations) {
        List<Long> postIds = relations.stream()
                .map(SysmUserExtraRole::getPostId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (postIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, SysmPost> postMap = new HashMap<>();
        for (SysmPost post : postMapper.selectBatchIds(postIds)) {
            postMap.put(post.getId(), post);
        }
        return postMap;
    }

    /**
     * 补齐冗余展示字段：角色名称 / 角色编码 / 角色备注 / 岗位名称，以及范围里的部门 id
     */
    private SysmUserExtraRoleResponse toResponse(SysmUserExtraRole relation, Map<Long, SysmRole> roleMap,
                                                 Map<Long, SysmPost> postMap) {
        SysmUserExtraRoleResponse response = new SysmUserExtraRoleResponse();
        BeanUtils.copyProperties(relation, response);
        response.setDataScopeDeptIds(DataScopeFields.fromDeptsColumn(relation.getDataScopeDepts()));
        SysmPost post = relation.getPostId() == null ? null : postMap.get(relation.getPostId());
        response.setPostName(post == null ? "-" : post.getPostName());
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
