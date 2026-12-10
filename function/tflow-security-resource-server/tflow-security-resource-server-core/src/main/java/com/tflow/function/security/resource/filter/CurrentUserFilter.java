package com.tflow.function.security.resource.filter;

import com.tflow.app.sys.api.dto.CurrentUserProfile;
import com.tflow.app.sys.api.dto.UserInfo;
import com.tflow.app.sys.api.feign.UserFeignClient;
import com.tflow.function.common.security.authentication.AuthUserAuthentication;
import com.tflow.function.common.security.entity.AuthUser;
import com.tflow.function.common.struct.Result;
import com.tflow.function.common.utils.ResponseUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authorization.AuthenticatedAuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.function.Supplier;

/**
 * 当前登录用户查询 —— docs/API.md §1.1 {@code GET /api/currentUser}。
 *
 * <p><b>为什么是 Filter 而不是 Controller：</b>这个端点跟 {@code /api/permissions/check}
 * 一样，是「会话上下文相关的读操作」，每个资源服务器都要能应答（前端拿到
 * {@code /api/currentUser} 的路径就调，不关心落在哪个服务上），
 * 所以放在共享模块里由 {@code ResourceServerSecurityConfig} 统一挂上。
 *
 * <p><b>响应体只含展示字段：</b>内部接口的 {@code UserInfo} 带密码哈希，
 * 这里转成 {@link CurrentUserProfile} 再吐出去，密码哈希不出 sys-server。
 */
public class CurrentUserFilter extends OncePerRequestFilter {

    private RequestMatcher requestMatcher;

    private final JsonMapper jsonMapper;
    private final UserFeignClient userFeignClient;

    private AuthenticatedAuthorizationManager<Object> authenticated = AuthenticatedAuthorizationManager.authenticated();
    private Supplier<SecurityContextHolderStrategy> securityContextHolderStrategy = SecurityContextHolder::getContextHolderStrategy;

    public CurrentUserFilter(String appName, JsonMapper jsonMapper, UserFeignClient userFeignClient) {
        this.requestMatcher = PathPatternRequestMatcher.withDefaults()
                .matcher(HttpMethod.GET, "/api/" + appName + "/currentUser");
        this.jsonMapper = jsonMapper;
        this.userFeignClient = userFeignClient;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {

        if (!requestMatcher.matches(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        if (!authenticated.authorize(this::getAuthentication, new Object()).isGranted()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        AuthUserAuthentication authentication = (AuthUserAuthentication) getAuthentication();
        AuthUser authUser = (AuthUser) authentication.getPrincipal();

        UserInfo user = userFeignClient.getById(authUser.getUserId());
        if (user == null) {
            // token 里的用户在新版 user 表里查不到 —— 当作没登录
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        Result<CurrentUserProfile> result = Result.ok(toProfile(user, authUser.getCurrentPostId()));
        ResponseUtils.writeJson(response, jsonMapper, result);
    }

    /**
     * 内部 DTO → 前端展示 DTO（只留展示字段，密码哈希不出这一步）。
     *
     * <p>密码强度暂时没有落库（库里只存哈希，反推不出长度），统一返回默认值。
     *
     * <p>{@code currentPostId} 取的是<b>当前这张 token</b> 里的 {@code current_post_id}，
     * 不是实时查库 —— 前端拿它比对界面上的岗位，才能发现「切了岗但 token 还没换」。
     */
    private CurrentUserProfile toProfile(UserInfo user, Long currentPostId) {
        CurrentUserProfile profile = new CurrentUserProfile();
        profile.setId(user.getId());
        profile.setUsername(user.getUsername());
        profile.setTenantId(user.getTenantId());
        profile.setDisplayName(user.getDisplayName());
        profile.setEmail(user.getEmail());
        profile.setPhone(user.getPhone());
        profile.setCurrentPostId(currentPostId);
        profile.setPasswordStrength(CurrentUserProfile.DEFAULT_PASSWORD_STRENGTH);
        return profile;
    }

    private Authentication getAuthentication() {
        Authentication authentication = this.securityContextHolderStrategy.get().getContext().getAuthentication();
        if (authentication == null) {
            throw new AuthenticationCredentialsNotFoundException(
                    "An Authentication object was not found in the SecurityContext");
        }
        return authentication;
    }
}
