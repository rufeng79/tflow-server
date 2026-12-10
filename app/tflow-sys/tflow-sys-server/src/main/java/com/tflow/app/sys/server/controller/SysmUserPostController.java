package com.tflow.app.sys.server.controller;

import com.tflow.app.sys.server.dto.SysmUserPostCreateRequest;
import com.tflow.app.sys.server.dto.SysmUserPostUpdateRequest;
import com.tflow.app.sys.server.response.SysmUserPostResponse;
import com.tflow.app.sys.server.service.SysmUserPostService;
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
 * 新版「系统管理」用户-岗位接口 —— docs/API.md §16.6。
 */
@RestController
@RequestMapping("/api/sys-server")
@RequiredArgsConstructor
public class SysmUserPostController {

    private final SysmUserPostService userPostService;

    /**
     * GET /api/sys-server/user-posts —— 查询用户的岗位
     */
    @GetMapping("/user-posts")
    @PreAuthorize("hasAuthority('userPost:api:list')")
    public Result<List<SysmUserPostResponse>> listUserPosts(@RequestParam Long userId) {
        return Result.ok(userPostService.listUserPosts(userId));
    }

    /**
     * POST /api/sys-server/user-post —— 给用户分配岗位
     */
    @PostMapping("/user-post")
    @PreAuthorize("hasAuthority('userPost:api:create')")
    public Result<SysmUserPostResponse> createUserPost(@RequestBody SysmUserPostCreateRequest request) {
        return Result.ok(userPostService.createUserPost(request));
    }

    /**
     * PUT /api/sys-server/user-post/{id} —— 更新任职记录
     */
    @PutMapping("/user-post/{id}")
    @PreAuthorize("hasAuthority('userPost:api:update')")
    public Result<SysmUserPostResponse> updateUserPost(@PathVariable Long id,
                                                        @RequestBody SysmUserPostUpdateRequest request) {
        return Result.ok(userPostService.updateUserPost(id, request));
    }

    /**
     * DELETE /api/sys-server/user-post/{id} —— 取消岗位
     */
    @DeleteMapping("/user-post/{id}")
    @PreAuthorize("hasAuthority('userPost:api:delete')")
    public Result<SysmUserPostResponse> deleteUserPost(@PathVariable Long id) {
        return Result.ok(userPostService.deleteUserPost(id));
    }

    /**
     * PUT /api/sys-server/user-post/{id}/default —— 设为默认岗位（管理员）
     *
     * <p>默认岗位是后台口径，一个用户最多一个；用户当前登录用哪个岗位由切换岗位决定，
     * 这里不会改动它。
     */
    @PutMapping("/user-post/{id}/default")
    @PreAuthorize("hasAuthority('userPost:api:update')")
    public Result<SysmUserPostResponse> setDefaultUserPost(@PathVariable Long id) {
        return Result.ok(userPostService.setDefaultUserPost(id));
    }
}
