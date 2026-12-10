package com.tflow.function.security.resource.filter;

import com.tflow.app.sys.api.dto.PermissionNode;
import com.tflow.app.sys.api.feign.PermissionFeignClient;
import com.tflow.function.common.security.entity.AuthUser;
import com.tflow.function.common.struct.Result;
import com.tflow.function.common.support.TenantSupport;
import com.tflow.function.common.utils.ResponseUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.List;
import java.util.function.Supplier;

/**
 * 当前登录用户的菜单树 —— {@code GET /api/{appName}/menus}。
 *
 * <p><b>为什么是 Filter 而不是 Controller：</b>和 {@link CurrentUserFilter} 完全同理。
 * 菜单树是「会话上下文相关的读操作」，即「我是谁 → 我能看到哪些菜单」，
 * 前端拿到的路径是 {@code /api/<本应用>/menus}，不关心这个请求最终落到哪个服务。
 * 放在共享模块里由 {@code ResourceServerSecurityConfig} 统一挂上，
 * 每个资源服务器都能应答，且菜单天然限定在<b>本应用</b>的 client 作用域内
 * （= 自己的 {@code spring.application.name}）。
 *
 * <p><b>数据来源：</b>走 {@link PermissionFeignClient} 调 sys-server 的内部端点
 * {@code GET /internal/permission/user/{id}/client/{clientName}/menus}。
 * 树的组装（SUPER_ADMIN 放行、按 {@code role_perm} 过滤、授权上溯）全在 sys-server，
 * 这里只负责「认出是谁 → 取回来 → 原样吐出去」。
 *
 * <p><b>未登录：</b>直接 401，不进入 Feign 调用。
 *
 * <p><b>Sys-server 自己也会走这条 Feign：</b>与 {@code /currentUser} 一样，
 * 不做本地短路 —— 保持「所有资源服务器一个实现」的一致性，代价是 sys-server 多一跳。
 */
@Slf4j
public class MenuTreeFilter extends OncePerRequestFilter {

    private final RequestMatcher requestMatcher;
    private final JsonMapper jsonMapper;
    private final PermissionFeignClient permissionFeignClient;

    /**
     * 资源服务器所属 client 的 OAuth client_id 字符串 —— 本进程的
     * {@code spring.application.name}。sys-server 据此把菜单限定到本 client。
     */
    private final String clientName;

    private final Supplier<SecurityContextHolderStrategy> securityContextHolderStrategy =
            SecurityContextHolder::getContextHolderStrategy;

    public MenuTreeFilter(String appName, JsonMapper jsonMapper, PermissionFeignClient permissionFeignClient) {
        this.requestMatcher = PathPatternRequestMatcher.withDefaults()
                .matcher(HttpMethod.GET, "/api/" + appName + "/menus");
        this.jsonMapper = jsonMapper;
        this.permissionFeignClient = permissionFeignClient;
        this.clientName = appName;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        if (!requestMatcher.matches(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        Authentication authentication = this.securityContextHolderStrategy.get().getContext().getAuthentication();
        // 未登录（或认证主体不是本系统的 AuthUser）：直接 401，不往下游发请求
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AuthUser authUser)
                || authUser.getUserId() == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        Result<List<PermissionNode>> result;
        try {
            result = permissionFeignClient.getMenus(authUser.getUserId(), clientName);
        } catch (Exception e) {
            // 菜单取不到就整页空壳，前端会退化成「没有菜单」而不是白屏；
            // 这里必须自己兜住 —— Filter 抛出去的异常不会经过 @RestControllerAdvice。
            log.warn("拉取菜单树失败, userId={}, client={}: {}", authUser.getUserId(), clientName, e.getMessage());
            ResponseUtils.writeJson(response, jsonMapper, Result.error("500", "菜单服务暂不可用"));
            return;
        }

        if (result.isSuccess() && result.getData().isEmpty() && !TenantSupport.isPlatformTenant()) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        ResponseUtils.writeJson(response, jsonMapper, result);
    }
}
