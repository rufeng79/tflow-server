package com.tflow.app.sys.server.controller;

import com.tflow.app.sys.api.dto.CurrentUserProfile;
import com.tflow.app.sys.server.dto.CurrentUserPasswordRequest;
import com.tflow.app.sys.server.dto.CurrentUserUpdateRequest;
import com.tflow.app.sys.server.dto.SwitchCurrentPostRequest;
import com.tflow.app.sys.server.entity.SysmUser;
import com.tflow.app.sys.server.response.SysmUserPostResponse;
import com.tflow.app.sys.server.service.SysmUserPostService;
import com.tflow.app.sys.server.service.SysmUserService;
import com.tflow.app.sys.server.support.SystemErrors;
import com.tflow.function.common.security.UserUtils;
import com.tflow.function.common.struct.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 当前登录用户自助维护 —— docs/API.md §1.12 / §1.13。
 *
 * <p><b>为什么放在 sys-server：</b>{@code user} 表和密码编码器都在这边，
 * 写操作直接落库，不用绕内部接口再跳回来。读操作
 * （{@code GET /currentUser}）由共享模块的 {@code CurrentUserFilter} 提供，
 * 响应体形状与这里的 {@link CurrentUserProfile} 一致。
 */
@RestController
@RequestMapping("/api/sys-server")
@RequiredArgsConstructor
public class CurrentUserController {

    private final SysmUserService userService;
    private final SysmUserPostService userPostService;

    /**
     * PUT /currentUser —— 更新当前用户基本信息（docs/API.md §1.12）。
     *
     * <p>字段不传表示不修改；手机号传 {@code null} 表示清空。
     * 返回更新后的用户资料（形状同 {@code GET /currentUser}）。
     */
    @PutMapping("/currentUser")
    public Result<CurrentUserProfile> updateCurrentUser(@RequestBody CurrentUserUpdateRequest request) {
        Long userId = requireCurrentUserId();

        SysmUser user = userService.updateOwnProfile(userId, request);
        return Result.ok(toProfile(user));
    }

    /**
     * PUT /currentUser/password —— 修改当前用户密码（docs/API.md §1.13）。
     *
     * <p>原密码不正确 → {@code PWD-401}；新密码不足 6 位 / 与原密码相同 → {@code PWD-400}。
     */
    @PutMapping("/currentUser/password")
    public Result<Void> changeCurrentUserPassword(@RequestBody CurrentUserPasswordRequest request) {
        Long userId = requireCurrentUserId();

        userService.changeOwnPassword(userId, request);
        return Result.ok();
    }

    /**
     * GET /currentUser/posts —— 当前登录用户的在岗岗位（切换岗位下拉用）。
     *
     * <p>自助接口，不要求 {@code userPost:api:list} 权限 —— 用户看自己的岗位不需要授权。
     * 响应里的 {@code isCurrent} 标识用户当前登录用的是哪个岗位，
     * {@code isDefault} 是管理员设置的默认岗位，两者不是一回事。
     */
    @GetMapping("/currentUser/posts")
    public Result<List<SysmUserPostResponse>> myPosts() {
        Long userId = requireCurrentUserId();

        return Result.ok(userPostService.listActiveUserPosts(userId));
    }

    /**
     * PUT /currentUser/current-post —— 切换自己的当前登录岗位。
     *
     * <p>只改 {@code user_post.is_current}，不动默认岗位；也不签发 token：
     * 前端拿到成功后要调一次 refreshToken，新的 access token 才会带上新岗位的
     * 部门 / 公司 / 岗位角色。
     */
    @PutMapping("/currentUser/current-post")
    public Result<SysmUserPostResponse> switchCurrentPost(@RequestBody SwitchCurrentPostRequest request) {
        Long userId = requireCurrentUserId();

        return Result.ok(userPostService.switchOwnCurrentPost(userId, request.getPostId()));
    }

    /**
     * 取当前登录用户 id —— 取不到就是「未登录」（docs/API.md §1.12 / §1.13 的 {@code 401}）。
     *
     * <p>正常情况下请求走不到这里 —— 资源服务器的安全链是
     * {@code anyRequest().authenticated()}，未登录的请求在进 MVC 之前就被
     * 拦成 HTTP 401 了。
     */
    private Long requireCurrentUserId() {
        Long userId = UserUtils.currentUserId();
        if (userId == null) {
            throw SystemErrors.of("401", "system.currentuser.notlogin");
        }
        return userId;
    }

    /**
     * 用户实体 → 前端展示 DTO。
     *
     * <p>密码强度暂时没有落库（库里只存哈希，反推不出长度），统一返回默认值。
     *
     * <p>{@code currentPostId} 取当前 token 里的 {@code current_post_id}，与
     * {@code GET /currentUser} 保持一致 —— 这个接口返回的是「旧」岗位时，
     * 前端才知道该续签 token。
     */
    private CurrentUserProfile toProfile(SysmUser user) {
        CurrentUserProfile profile = new CurrentUserProfile();
        profile.setId(user.getId());
        profile.setUsername(user.getUsername());
        profile.setDisplayName(user.getDisplayName());
        profile.setEmail(user.getEmail());
        profile.setPhone(user.getPhone());
        profile.setCurrentPostId(UserUtils.currentPostId());
        profile.setPasswordStrength(CurrentUserProfile.DEFAULT_PASSWORD_STRENGTH);
        return profile;
    }
}
