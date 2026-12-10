package com.tflow.function.common.security;

import com.tflow.function.common.security.authentication.AuthUserAuthentication;
import com.tflow.function.common.security.entity.AuthUser;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

public abstract class UserUtils {

    public static AuthUser currentUser() {
        SecurityContext context = SecurityContextHolder.getContext();
        Authentication authentication = context.getAuthentication();
        if (authentication == null) {
            return null;
        }
        if (authentication instanceof AuthUserAuthentication userAuthentication) {
            return userAuthentication.getAuthUser();
        }

        return null;
    }

    public static String currentUsername() {
        SecurityContext context = SecurityContextHolder.getContext();
        AuthUserAuthentication authentication = (AuthUserAuthentication) context.getAuthentication();
        if (authentication == null) {
            return null;
        }
        return authentication.getAuthUser().getUsername();
    }

    public static Long currentUserId() {
        SecurityContext context = SecurityContextHolder.getContext();
        AuthUserAuthentication authentication = (AuthUserAuthentication) context.getAuthentication();
        if (authentication == null) {
            return null;
        }
        return authentication.getAuthUser().getUserId();
    }

    public static Long currentTenantId() {
        SecurityContext context = SecurityContextHolder.getContext();
        AuthUserAuthentication authentication = (AuthUserAuthentication) context.getAuthentication();
        if (authentication == null) {
            return null;
        }
        return authentication.getAuthUser().getTenantId();
    }

    /**
     * 当前用户所属公司 id —— 登录时放进 JWT 的
     */
    public static Long currentUserCompanyId() {
        AuthUser user = currentUser();
        return user == null ? null : user.getCompanyId();
    }

    /**
     * 当前用户所属子公司 id —— 登录时放进 JWT 的
     */
    public static Long currentUserSubsidiaryId() {
        AuthUser user = currentUser();
        return user == null ? null : user.getSubsidiaryId();
    }

    /**
     * 当前用户所属部门 id —— 登录时放进 JWT 的
     *
     * <p>用户直接挂在公司 / 子公司节点上时，返回那个公司 / 子公司的 id。
     */
    public static Long currentUserDeptId() {
        AuthUser user = currentUser();
        return user == null ? null : user.getDeptId();
    }

    /**
     * 当前用户所属的顶级部门 id —— 登录时放进 JWT 的
     *
     * <p>「顶级部门」= 部门向上回溯到的最高一级机构类型为「部门」的节点；
     * 整条链上没有部门节点时为 {@code null}。
     */
    public static Long currentUserTopDeptId() {
        AuthUser user = currentUser();
        return user == null ? null : user.getTopDeptId();
    }

    /**
     * 当前登录岗位 id —— 签发 token 时写进 {@code current_post_id} 的值
     *
     * <p>注意这是<b>这张 token 里</b>的岗位：用户切岗后还没续签时，它仍是旧岗位。
     */
    public static Long currentPostId() {
        AuthUser user = currentUser();
        return user == null ? null : user.getCurrentPostId();
    }
}
