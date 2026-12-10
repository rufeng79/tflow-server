package com.tflow.app.sys.server.service;

import com.tflow.app.sys.server.dto.SysmUserPostCreateRequest;
import com.tflow.app.sys.server.dto.SysmUserPostUpdateRequest;
import com.tflow.app.sys.server.response.SysmUserPostResponse;

import java.util.List;

/**
 * 新版「系统管理」用户-岗位服务 —— docs/API.md §16.6。
 *
 * <p>给用户分配的是岗位（不是职务）；岗位本身挂在部门下并关联职务，
 * 所以一条任职记录同时决定了「在哪个部门、什么职务、拿哪些角色」。
 */
public interface SysmUserPostService {

    /**
     * 查询某用户的任职记录（含已离任的，按 id 升序）
     */
    List<SysmUserPostResponse> listUserPosts(Long userId);

    /**
     * 某用户当前在职的岗位 —— 切换岗位下拉用
     */
    List<SysmUserPostResponse> listActiveUserPosts(Long userId);

    SysmUserPostResponse createUserPost(SysmUserPostCreateRequest request);

    SysmUserPostResponse updateUserPost(Long id, SysmUserPostUpdateRequest request);

    SysmUserPostResponse deleteUserPost(Long id);

    /**
     * 把某条任职记录设为该用户的默认岗位（管理员操作，只在「分配岗位」里改）。
     *
     * <p>默认岗位是后台口径：用户还没有当前岗位时作为兜底。它<b>不决定</b>用户当前
     * 登录用的是哪个岗位 —— 那由 {@code is_current} 表示。一个用户最多只有一个默认岗位。
     *
     * @param id 任职记录 id
     */
    SysmUserPostResponse setDefaultUserPost(Long id);

    /**
     * 当前用户切换到自己的某个岗位（自助操作）。
     *
     * <p>只改 {@code is_current}，不碰默认岗位；只允许操作自己名下的在职岗位。
     * token 里的部门 / 公司 / 岗位角色在下次签发时才会按新岗位重算。
     *
     * @param userId 当前登录用户
     * @param postId 目标岗位 id
     */
    SysmUserPostResponse switchOwnCurrentPost(Long userId, Long postId);
}
