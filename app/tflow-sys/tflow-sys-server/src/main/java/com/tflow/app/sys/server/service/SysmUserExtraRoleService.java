package com.tflow.app.sys.server.service;

import com.tflow.app.sys.server.dto.SysmUserExtraRoleCreateRequest;
import com.tflow.app.sys.server.dto.SysmUserExtraRoleUpdateRequest;
import com.tflow.app.sys.server.response.SysmUserExtraRoleResponse;

import java.util.List;

/**
 * 新版「系统管理」用户-额外角色服务 —— docs/API.md §16.8。
 */
public interface SysmUserExtraRoleService {

    /**
     * 按用户 id 查询其额外角色
     */
    List<SysmUserExtraRoleResponse> listUserExtraRoles(Long userId);

    SysmUserExtraRoleResponse createUserExtraRole(SysmUserExtraRoleCreateRequest request);

    SysmUserExtraRoleResponse updateUserExtraRole(Long id, SysmUserExtraRoleUpdateRequest request);

    SysmUserExtraRoleResponse deleteUserExtraRole(Long id);
}
