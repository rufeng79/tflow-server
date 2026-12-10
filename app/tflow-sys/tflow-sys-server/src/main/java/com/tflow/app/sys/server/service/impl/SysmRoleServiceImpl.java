package com.tflow.app.sys.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.sys.server.support.SystemErrors;
import com.tflow.app.sys.server.dto.SysmRoleCreateRequest;
import com.tflow.app.sys.server.dto.SysmRoleUpdateRequest;
import com.tflow.app.sys.server.entity.SysmPostRole;
import com.tflow.app.sys.server.entity.SysmRole;
import com.tflow.app.sys.server.entity.SysmRolePerm;
import com.tflow.app.sys.server.entity.SysmUserExtraRole;
import com.tflow.app.sys.server.mapper.SysmPostRoleMapper;
import com.tflow.app.sys.server.mapper.SysmRoleMapper;
import com.tflow.app.sys.server.mapper.SysmRolePermMapper;
import com.tflow.app.sys.server.mapper.SysmUserExtraRoleMapper;
import com.tflow.app.sys.server.response.SysmRoleResponse;
import com.tflow.app.sys.server.response.SysmRoleSimpleResponse;
import com.tflow.app.sys.server.service.SysmRoleService;
import com.tflow.function.common.struct.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 新版「系统管理」角色服务实现 —— docs/API.md §16.4。
 */
@Service
@RequiredArgsConstructor
public class SysmRoleServiceImpl extends ServiceImpl<SysmRoleMapper, SysmRole> implements SysmRoleService {

    private final SysmPostRoleMapper postRoleMapper;
    private final SysmRolePermMapper rolePermMapper;
    private final SysmUserExtraRoleMapper userExtraRoleMapper;

    @Override
    public PageResponse<SysmRoleResponse> listRoles(String roleName, String roleCode, int page, int size) {
        LambdaQueryWrapper<SysmRole> wrapper = new LambdaQueryWrapper<>();
        if (roleName != null && !roleName.isBlank()) {
            wrapper.like(SysmRole::getRoleName, roleName.trim());
        }
        if (roleCode != null && !roleCode.isBlank()) {
            wrapper.like(SysmRole::getRoleCode, roleCode.trim());
        }
        wrapper.orderByAsc(SysmRole::getId);

        Page<SysmRole> pageResult = baseMapper.selectPage(new Page<>(page, size), wrapper);
        List<SysmRoleResponse> list = toResponses(pageResult.getRecords());
        return new PageResponse<>(list, (int) pageResult.getCurrent(), (int) pageResult.getSize(), pageResult.getTotal());
    }

    @Override
    public List<SysmRoleSimpleResponse> listAllRoles() {
        List<SysmRole> roles = baseMapper.selectList(new LambdaQueryWrapper<SysmRole>()
                .orderByAsc(SysmRole::getId));
        return roles.stream().map(this::toSimpleResponse).toList();
    }

    @Override
    @Transactional
    public SysmRoleResponse createRole(SysmRoleCreateRequest request) {
        SystemErrors.requireText(request.getRoleName(), "ROLE-400", "system.role.name.coderequired");
        SystemErrors.requireText(request.getRoleCode(), "ROLE-400", "system.role.name.coderequired");
        SystemErrors.requireMaxLength(request.getRoleName(), 100, "ROLE-400", "validation.rolename.size");
        SystemErrors.requireMaxLength(request.getRoleCode(), 50, "ROLE-400", "validation.rolecode.size");
        SystemErrors.requireMaxLength(request.getRemark(), 500, "ROLE-400", "validation.remark.size");

        SystemErrors.require(countByCode(request.getRoleCode(), null) == 0, "ROLE-409", "system.role.code.exists");

        SysmRole role = new SysmRole();
        role.setRoleName(request.getRoleName().trim());
        role.setRoleCode(request.getRoleCode().trim());
        role.setRemark(request.getRemark());
        baseMapper.insert(role);
        return toResponse(role);
    }

    @Override
    @Transactional
    public SysmRoleResponse updateRole(Long id, SysmRoleUpdateRequest request) {
        SysmRole role = baseMapper.selectById(id);
        SystemErrors.require(role != null, "ROLE-404", "system.role.notfound");

        if (request.getRoleCode() != null) {
            SystemErrors.requireMaxLength(request.getRoleCode(), 50, "ROLE-400", "validation.rolecode.size");
            SystemErrors.require(countByCode(request.getRoleCode(), id) == 0, "ROLE-409", "system.role.code.exists");
        }
        SystemErrors.requireMaxLength(request.getRoleName(), 100, "ROLE-400", "validation.rolename.size");
        SystemErrors.requireMaxLength(request.getRemark(), 500, "ROLE-400", "validation.remark.size");

        if (request.getRoleName() != null) {
            role.setRoleName(request.getRoleName().trim());
        }
        if (request.getRoleCode() != null) {
            role.setRoleCode(request.getRoleCode().trim());
        }
        if (request.getRemark() != null) {
            role.setRemark(request.getRemark());
        }

        baseMapper.updateById(role);
        return toResponse(role);
    }

    @Override
    @Transactional
    public SysmRoleResponse deleteRole(Long id) {
        SysmRole role = baseMapper.selectById(id);
        SystemErrors.require(role != null, "ROLE-404", "system.role.notfound");

        boolean hasPost = postRoleMapper.exists(new LambdaQueryWrapper<SysmPostRole>()
                .eq(SysmPostRole::getRoleId, id));
        SystemErrors.require(!hasPost, "ROLE-409", "system.role.has.position");

        boolean hasPerm = rolePermMapper.exists(new LambdaQueryWrapper<SysmRolePerm>()
                .eq(SysmRolePerm::getRoleId, id));
        SystemErrors.require(!hasPerm, "ROLE-409", "system.role.has.perm");

        boolean hasUser = userExtraRoleMapper.exists(new LambdaQueryWrapper<SysmUserExtraRole>()
                .eq(SysmUserExtraRole::getRoleId, id));
        SystemErrors.require(!hasUser, "ROLE-409", "system.role.has.user");

        baseMapper.deleteById(id);
        return toResponse(role);
    }

    @Override
    public SysmRole getRoleById(Long id) {
        return id == null ? null : baseMapper.selectById(id);
    }

    @Override
    public Map<Long, String> getRoleNameMap() {
        Map<Long, String> nameMap = new HashMap<>();
        for (SysmRole role : baseMapper.selectList(null)) {
            nameMap.put(role.getId(), role.getRoleName());
        }
        return nameMap;
    }

    private long countByCode(String roleCode, Long excludeId) {
        LambdaQueryWrapper<SysmRole> wrapper = new LambdaQueryWrapper<SysmRole>()
                .eq(SysmRole::getRoleCode, roleCode);
        if (excludeId != null) {
            wrapper.ne(SysmRole::getId, excludeId);
        }
        return baseMapper.selectCount(wrapper);
    }

    private SysmRoleSimpleResponse toSimpleResponse(SysmRole role) {
        SysmRoleSimpleResponse response = new SysmRoleSimpleResponse();
        BeanUtils.copyProperties(role, response);
        return response;
    }

    private SysmRoleResponse toResponse(SysmRole role) {
        SysmRoleResponse response = new SysmRoleResponse();
        BeanUtils.copyProperties(role, response);
        response.setPermCount(rolePermMapper.selectCount(new LambdaQueryWrapper<SysmRolePerm>()
                .eq(SysmRolePerm::getRoleId, role.getId())).intValue());
        return response;
    }

    private List<SysmRoleResponse> toResponses(List<SysmRole> roles) {
        if (roles.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, Long> permCountMap = getPermCountMap(roles.stream().map(SysmRole::getId).toList());
        List<SysmRoleResponse> list = new ArrayList<>(roles.size());
        for (SysmRole role : roles) {
            SysmRoleResponse response = new SysmRoleResponse();
            BeanUtils.copyProperties(role, response);
            response.setPermCount(permCountMap.getOrDefault(role.getId(), 0L).intValue());
            list.add(response);
        }
        return list;
    }

    /**
     * 角色 id → 已分配权限数
     */
    private Map<Long, Long> getPermCountMap(List<Long> roleIds) {
        if (roleIds.isEmpty()) {
            return Map.of();
        }
        List<SysmRolePerm> relations = rolePermMapper.selectList(new LambdaQueryWrapper<SysmRolePerm>()
                .in(SysmRolePerm::getRoleId, roleIds));
        Map<Long, Long> countMap = new HashMap<>();
        for (SysmRolePerm relation : relations) {
            countMap.merge(relation.getRoleId(), 1L, Long::sum);
        }
        return countMap;
    }
}
