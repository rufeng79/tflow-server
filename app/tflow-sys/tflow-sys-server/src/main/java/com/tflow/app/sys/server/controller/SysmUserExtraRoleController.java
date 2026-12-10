package com.tflow.app.sys.server.controller;

import com.tflow.app.sys.server.dto.SysmUserExtraRoleCreateRequest;
import com.tflow.app.sys.server.dto.SysmUserExtraRoleUpdateRequest;
import com.tflow.app.sys.server.response.SysmUserExtraRoleResponse;
import com.tflow.app.sys.server.service.SysmUserExtraRoleService;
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
 * 新版「系统管理」用户-额外角色接口 —— docs/API.md §16.8。
 */
@RestController
@RequestMapping("/api/sys-server")
@RequiredArgsConstructor
public class SysmUserExtraRoleController {

    private final SysmUserExtraRoleService userExtraRoleService;

    /**
     * GET /api/sys-server/user-extra-roles —— 查询用户额外角色
     */
    @GetMapping("/user-extra-roles")
    @PreAuthorize("hasAuthority('userExtraRole:api:list')")
    public Result<List<SysmUserExtraRoleResponse>> listUserExtraRoles(@RequestParam Long userId) {
        return Result.ok(userExtraRoleService.listUserExtraRoles(userId));
    }

    /**
     * POST /api/sys-server/user-extra-role —— 分配额外角色
     */
    @PostMapping("/user-extra-role")
    @PreAuthorize("hasAuthority('userExtraRole:api:create')")
    public Result<SysmUserExtraRoleResponse> createUserExtraRole(@RequestBody SysmUserExtraRoleCreateRequest request) {
        return Result.ok(userExtraRoleService.createUserExtraRole(request));
    }

    /**
     * PUT /api/sys-server/user-extra-role/{id} —— 更新额外角色过期时间
     */
    @PutMapping("/user-extra-role/{id}")
    @PreAuthorize("hasAuthority('userExtraRole:api:update')")
    public Result<SysmUserExtraRoleResponse> updateUserExtraRole(@PathVariable Long id,
                                                                  @RequestBody SysmUserExtraRoleUpdateRequest request) {
        return Result.ok(userExtraRoleService.updateUserExtraRole(id, request));
    }

    /**
     * DELETE /api/sys-server/user-extra-role/{id} —— 移除额外角色
     */
    @DeleteMapping("/user-extra-role/{id}")
    @PreAuthorize("hasAuthority('userExtraRole:api:delete')")
    public Result<SysmUserExtraRoleResponse> deleteUserExtraRole(@PathVariable Long id) {
        return Result.ok(userExtraRoleService.deleteUserExtraRole(id));
    }
}
