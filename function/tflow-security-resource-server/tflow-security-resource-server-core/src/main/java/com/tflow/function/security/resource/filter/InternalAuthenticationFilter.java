package com.tflow.function.security.resource.filter;


import com.tflow.function.common.constant.TokenConstants;
import com.tflow.function.common.context.TenantContextHolder;
import com.tflow.function.common.security.authentication.InternalAuthentication;
import com.tflow.function.common.security.entity.AuthUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@RequiredArgsConstructor
@Slf4j
public class InternalAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String ROLE_USER = "ROLE_USER";

    private final AuthenticationManager authenticationManager;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        boolean userContextSet = false;

        try {
            // ===== (1) 服务 token 认证 =====
            // /internal/** 是强服务调用约定：必须有 Authorization: Bearer header。
            // 缺失或格式不对 → 直接 401，不委托给后续的 AuthorizationFilter。
            String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (authorization == null || !startsWithIgnoreCase(authorization, BEARER_PREFIX)) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
            String token = authorization.substring(BEARER_PREFIX.length()).trim();
            if (token.isEmpty()) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }

            // AuthenticationManager 内部链路：
            //   JwtAuthenticationProvider.decode(token) → Jwt
            //     → ServiceAuthenticationConverter.convert(Jwt) → ServiceAuthentication
            // 失败抛 OAuth2AuthenticationException（继承自 AuthenticationException）
            InternalAuthentication result;
            try {
                result = (InternalAuthentication) authenticationManager.authenticate(new BearerTokenAuthenticationToken(token));
            } catch (AuthenticationException ex) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
            SecurityContextHolder.getContext().setAuthentication(result);
            userContextSet = true;

            // ===== (2) 用户上下文（可选）=====
            // X-User-Context 头可有可无 —— 服务间纯转发调用不带用户态；
            // 带用户态的链路（auth-server 经 Feign 调 mfa-server）才会有这个头。
            String userIdHeader = request.getHeader(TokenConstants.USER_CONTEXT_HEADER_NAME);
            String tenantIdHeader = request.getHeader(TokenConstants.TENANT_ID_HEADER_NAME);
            if (userIdHeader != null && !userIdHeader.isBlank()) {
                try {
                    Long userId = Long.parseLong(userIdHeader.trim());
                    Long tenantId = Long.parseLong(tenantIdHeader.trim());

                    TenantContextHolder.setTenantId(tenantId);

                    AuthUser authUser = new AuthUser(tenantId, userId, "empty", null,
                            List.of(new SimpleGrantedAuthority(ROLE_USER)));

                    result.setAuthUser(authUser);
                } catch (NumberFormatException ignored) {
                    // 格式错（不是 Long）：静默忽略，让 service-only 链路继续
                    log.warn("no user id found");
                }
            }

            filterChain.doFilter(request, response);

        } finally {
            if (userContextSet) {
                SecurityContextHolder.clearContext();
            }
            TenantContextHolder.clear();
        }
    }

    private static boolean startsWithIgnoreCase(String value, String prefix) {
        return value.regionMatches(true, 0, prefix, 0, prefix.length());
    }
}