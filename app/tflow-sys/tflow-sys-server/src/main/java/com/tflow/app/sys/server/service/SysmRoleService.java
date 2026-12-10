package com.tflow.app.sys.server.service;

import com.tflow.app.sys.server.dto.SysmRoleCreateRequest;
import com.tflow.app.sys.server.dto.SysmRoleUpdateRequest;
import com.tflow.app.sys.server.entity.SysmRole;
import com.tflow.app.sys.server.response.SysmRoleResponse;
import com.tflow.app.sys.server.response.SysmRoleSimpleResponse;
import com.tflow.function.common.struct.PageResponse;

import java.util.List;
import java.util.Map;

/**
 * 新版「系统管理」角色服务 —— docs/API.md §16.4。
 */
public interface SysmRoleService {

    PageResponse<SysmRoleResponse> listRoles(String roleName, String roleCode, int page, int size);

    /**
     * 查询全部角色（原始字段，扁平数组，不分页）
     */
    List<SysmRoleSimpleResponse> listAllRoles();

    SysmRoleResponse createRole(SysmRoleCreateRequest request);

    SysmRoleResponse updateRole(Long id, SysmRoleUpdateRequest request);

    SysmRoleResponse deleteRole(Long id);

    /**
     * 按 id 取角色，不存在返回 {@code null}
     */
    SysmRole getRoleById(Long id);

    /**
     * 角色 id → 角色名称
     */
    Map<Long, String> getRoleNameMap();
}
