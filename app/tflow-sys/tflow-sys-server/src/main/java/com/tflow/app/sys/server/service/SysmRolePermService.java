package com.tflow.app.sys.server.service;

import com.tflow.app.sys.server.dto.SysmRolePermBatchSaveRequest;
import com.tflow.app.sys.server.dto.SysmRolePermCreateRequest;
import com.tflow.app.sys.server.response.SysmRolePermResponse;

import java.util.List;

/**
 * 新版「系统管理」角色-权限服务 —— docs/API.md §16.9。
 */
public interface SysmRolePermService {

    /**
     * 按角色 id 查询它已拥有的权限绑定
     */
    List<SysmRolePermResponse> listRolePerms(Long roleId);

    SysmRolePermResponse createRolePerm(SysmRolePermCreateRequest request);

    SysmRolePermResponse deleteRolePerm(Long id);

    /**
     * 批量保存角色权限 —— docs/API.md §16.9.4。
     *
     * <p>覆盖式（幂等）：{@code permIds} 是保存后该角色应拥有的权限全集，
     * 多余的绑定删除、缺失的绑定新增；传空列表表示清空该角色的全部权限。
     *
     * @param request 角色 id + 权限 id 全集
     * @return 保存后的权限绑定列表（字段同 {@link #listRolePerms(Long)}）
     */
    List<SysmRolePermResponse> saveRolePerms(SysmRolePermBatchSaveRequest request);
}
