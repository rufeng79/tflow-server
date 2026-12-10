package com.tflow.app.sys.server.controller;

import com.tflow.app.sys.server.dto.SysmRoleCreateRequest;
import com.tflow.app.sys.server.dto.SysmRoleUpdateRequest;
import com.tflow.app.sys.server.response.SysmRoleResponse;
import com.tflow.app.sys.server.response.SysmRoleSimpleResponse;
import com.tflow.app.sys.server.service.SysmRoleService;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.struct.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 新版「系统管理」角色接口 —— docs/API.md §16.4。
 *
 * <p>与老版 {@code /api/role} 是两套独立实现，数据互不相通。
 */
@RestController
@RequestMapping("/api/sys-server")
@RequiredArgsConstructor
public class SysmRoleController {

    private final SysmRoleService roleService;

    /**
     * GET /api/sys-server/roles —— 分页查询角色
     */
    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('role:api:list')")
    public Result<PageResponse<SysmRoleResponse>> listRoles(
            @RequestParam(required = false) String roleName,
            @RequestParam(required = false) String roleCode,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return Result.ok(roleService.listRoles(roleName, roleCode, page, size));
    }

    /**
     * GET /api/sys-server/roles/all —— 查询全部角色（扁平数组，不分页）
     */
    @GetMapping("/roles/all")
    @PreAuthorize("hasAuthority('role:api:list')")
    public Result<List<SysmRoleSimpleResponse>> listAllRoles() {
        return Result.ok(roleService.listAllRoles());
    }

    /**
     * POST /api/sys-server/role —— 创建角色
     */
    @PostMapping("/role")
    @PreAuthorize("hasAuthority('role:api:create')")
    public Result<SysmRoleResponse> createRole(@RequestBody SysmRoleCreateRequest request) {
        return Result.ok(roleService.createRole(request));
    }

    /**
     * PUT /api/sys-server/role/{id} —— 更新角色
     */
    @PutMapping("/role/{id}")
    @PreAuthorize("hasAuthority('role:api:update')")
    public Result<SysmRoleResponse> updateRole(@PathVariable Long id, @RequestBody SysmRoleUpdateRequest request) {
        return Result.ok(roleService.updateRole(id, request));
    }

    /**
     * DELETE /api/sys-server/role/{id} —— 删除角色
     */
    @DeleteMapping("/role/{id}")
    @PreAuthorize("hasAuthority('role:api:delete')")
    public Result<SysmRoleResponse> deleteRole(@PathVariable Long id) {
        return Result.ok(roleService.deleteRole(id));
    }
}
