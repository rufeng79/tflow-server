package com.tflow.app.sys.server.controller;

import com.tflow.app.sys.server.dto.SysmRolePermBatchSaveRequest;
import com.tflow.app.sys.server.dto.SysmRolePermCreateRequest;
import com.tflow.app.sys.server.response.SysmRolePermResponse;
import com.tflow.app.sys.server.service.SysmRolePermService;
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
 * 新版「系统管理」角色-权限接口 —— docs/API.md §16.9。
 */
@RestController
@RequestMapping("/api/sys-server")
@RequiredArgsConstructor
public class SysmRolePermController {

    private final SysmRolePermService rolePermService;

    /**
     * GET /api/sys-server/role-perms —— 查询角色权限
     */
    @GetMapping("/role-perms")
    @PreAuthorize("hasAuthority('rolePerm:api:list')")
    public Result<List<SysmRolePermResponse>> listRolePerms(@RequestParam Long roleId) {
        return Result.ok(rolePermService.listRolePerms(roleId));
    }

    /**
     * POST /api/sys-server/role-perm —— 分配权限
     */
    @PostMapping("/role-perm")
    @PreAuthorize("hasAuthority('rolePerm:api:create')")
    public Result<SysmRolePermResponse> createRolePerm(@RequestBody SysmRolePermCreateRequest request) {
        return Result.ok(rolePermService.createRolePerm(request));
    }

    /**
     * DELETE /api/sys-server/role-perm/{id} —— 移除角色的权限（:id 是绑定记录主键）
     */
    @DeleteMapping("/role-perm/{id}")
    @PreAuthorize("hasAuthority('rolePerm:api:delete')")
    public Result<SysmRolePermResponse> deleteRolePerm(@PathVariable Long id) {
        return Result.ok(rolePermService.deleteRolePerm(id));
    }

    /**
     * PUT /api/sys-server/role-perm —— 批量保存角色权限（docs/API.md §16.9.4）
     *
     * <p>覆盖式（幂等）：{@code permIds} 是保存后该角色应拥有的权限全集，
     * 多余的绑定删除、缺失的绑定新增；传空数组表示清空该角色的全部权限。
     * 返回保存后的权限绑定列表。
     *
     * <p><b>权限码复用 {@code rolePerm:api:create}：</b>这个端点就是授权面板
     * 「保存」按钮背后的动作，语义上属于「分配权限」，跟单条新增同一个权限码，
     * 不需要额外的权限种子数据。
     */
    @PutMapping("/role-perm")
    @PreAuthorize("hasAuthority('rolePerm:api:create')")
    public Result<List<SysmRolePermResponse>> saveRolePerms(@RequestBody SysmRolePermBatchSaveRequest request) {
        return Result.ok(rolePermService.saveRolePerms(request));
    }
}
