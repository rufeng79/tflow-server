package com.tflow.app.sys.server.controller;

import com.tflow.app.sys.server.dto.SysmPostRoleCreateRequest;
import com.tflow.app.sys.server.dto.SysmPostRoleUpdateRequest;
import com.tflow.app.sys.server.response.SysmPostRoleResponse;
import com.tflow.app.sys.server.service.SysmPostRoleService;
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
 * 新版「系统管理」岗位-角色接口 —— docs/API.md §16.7。
 */
@RestController
@RequestMapping("/api/sys-server")
@RequiredArgsConstructor
public class SysmPostRoleController {

    private final SysmPostRoleService postRoleService;

    /**
     * GET /api/sys-server/post-roles —— 查询岗位已绑定的角色
     */
    @GetMapping("/post-roles")
    @PreAuthorize("hasAuthority('postRole:api:list')")
    public Result<List<SysmPostRoleResponse>> listPostRoles(@RequestParam Long postId) {
        return Result.ok(postRoleService.listPostRoles(postId));
    }

    /**
     * POST /api/sys-server/post-role —— 给岗位绑定角色
     */
    @PostMapping("/post-role")
    @PreAuthorize("hasAuthority('postRole:api:create')")
    public Result<SysmPostRoleResponse> createPostRole(@RequestBody SysmPostRoleCreateRequest request) {
        return Result.ok(postRoleService.createPostRole(request));
    }

    /**
     * PUT /api/sys-server/post-role/{id} —— 修改这条绑定的数据权限范围
     *
     * <p>权限点沿用 create：范围是本轮新增的字段，现网授权树里还没有单独的 update 权限点，
     * 新加一个会导致所有管理员都调不通。
     */
    @PutMapping("/post-role/{id}")
    @PreAuthorize("hasAuthority('postRole:api:create')")
    public Result<SysmPostRoleResponse> updatePostRole(@PathVariable Long id,
                                                       @RequestBody SysmPostRoleUpdateRequest request) {
        return Result.ok(postRoleService.updatePostRole(id, request));
    }

    /**
     * DELETE /api/sys-server/post-role/{id} —— 解除绑定
     */
    @DeleteMapping("/post-role/{id}")
    @PreAuthorize("hasAuthority('postRole:api:delete')")
    public Result<SysmPostRoleResponse> deletePostRole(@PathVariable Long id) {
        return Result.ok(postRoleService.deletePostRole(id));
    }
}
