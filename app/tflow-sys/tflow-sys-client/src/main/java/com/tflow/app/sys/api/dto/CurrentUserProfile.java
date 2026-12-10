package com.tflow.app.sys.api.dto;

import lombok.Data;

/**
 * 当前登录用户资料 —— docs/API.md §1.1 {@code GET /api/currentUser} 的响应体，
 * §1.12 {@code PUT /api/currentUser} 返回同一形状。
 *
 * <p><b>为什么不直接用 {@link UserInfo}：</b>{@code UserInfo} 是内部接口的
 * 传输对象，带着 {@code password}（哈希）等非展示字段 —— 直接吐给前端等于
 * 把密码哈希发到浏览器。这里单独定义一个只含展示字段的 DTO。
 */
@Data
public class CurrentUserProfile {

    /**
     * 密码强度的默认值 —— {@code weak} / {@code medium} / {@code strong}。
     *
     * <p><b>为什么是固定值：</b>库里只存密码哈希，事后算不出口令长度，
     * 而 {@code user} 表暂时不加强度列，所以统一返回这个默认值。
     */
    public static final String DEFAULT_PASSWORD_STRENGTH = "strong";

    /**
     * 用户 id
     */
    private Long id;

    /**
     * 用户名（登录标识，不可修改）
     */
    private String username;

    private Long tenantId;

    /**
     * 当前登录岗位 id —— 取自 JWT 的 {@code current_post_id} claim，<b>不是实时查库</b>
     *
     * <p>前端每次拿到它都会和界面上的当前岗位比对：不一致说明 token 还是切岗前的
     * 那一张，需要调一次 {@code /refreshToken} 重新签发。
     */
    private Long currentPostId;

    /**
     * 姓名
     */
    private String displayName;

    /**
     * 邮箱
     */
    private String email;

    /**
     * 手机号，未填写时为 {@code null}
     */
    private String phone;

    /**
     * 当前密码强度：{@code weak} / {@code medium} / {@code strong}
     */
    private String passwordStrength;
}
