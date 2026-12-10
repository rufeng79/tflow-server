package com.tflow.app.sys.server.service;

import com.tflow.app.sys.server.dto.SysmPostRoleCreateRequest;
import com.tflow.app.sys.server.dto.SysmPostRoleUpdateRequest;
import com.tflow.app.sys.server.response.SysmPostRoleResponse;

import java.util.List;

/**
 * 新版「系统管理」岗位-角色服务 —— docs/API.md §16.7。
 *
 * <p>角色挂在岗位上（不再挂职务），岗位带来的角色是用户权限的主要来源。
 * 每条绑定同时带一份数据权限范围（{@code data_scope}）。
 */
public interface SysmPostRoleService {

    /**
     * 查询某岗位已绑定的角色
     */
    List<SysmPostRoleResponse> listPostRoles(Long postId);

    /**
     * 给岗位绑定角色
     */
    SysmPostRoleResponse createPostRole(SysmPostRoleCreateRequest request);

    /**
     * 修改单条绑定的数据权限范围 —— 岗位与角色不可改
     */
    SysmPostRoleResponse updatePostRole(Long id, SysmPostRoleUpdateRequest request);

    /**
     * 解除单个绑定
     */
    SysmPostRoleResponse deletePostRole(Long id);
}
