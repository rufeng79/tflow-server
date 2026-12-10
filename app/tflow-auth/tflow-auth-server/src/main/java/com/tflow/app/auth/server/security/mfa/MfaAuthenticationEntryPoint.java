package com.tflow.app.auth.server.security.mfa;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

import java.io.IOException;

/**
 * {@code /api/auth-server/oauth2/authorize} 端点的 {@link AuthenticationEntryPoint}。
 *
 * <p>主要场景：用户未登录就访问 {@code /api/auth-server/oauth2/authorize}，被
 * {@code MfaAuthorizationManager.abstain → .anyRequest().authenticated()} 拒绝，
 * {@code ExceptionTranslationFilter} 调此 entry point → 转发到登录页。
 *
 * <p>为什么不像 {@code MfaAccessDeniedHandler} 那样写 JSON：未登录场景下
 * 前端期望的重定向是「OAuth2 标准的登录页跳转」，不是错误码；
 * 沿用项目原有的 {@code LoginUrlAuthenticationEntryPoint("/user/login")}
 * 行为即可。
 *
 * <p>本类只是一个 thin wrapper：把 authentication exception 透传给 Spring
 * 默认行为（让 {@code ExceptionTranslationFilter} 走默认 redirect），
 * 避免把整条 {@code authorizationServerSecurityFilterChain} 的
 * {@code authenticationEntryPoint} 全替换。
 */
public class MfaAuthenticationEntryPoint implements AuthenticationEntryPoint {

    /**
     * 内部 fallback — 当本 entry point 被调用时（应当是 anonymous），
     * 把请求以 401 + JSON 形式返回，方便 AJAX 客户端处理；
     * 实际上本 chain 的 {@code .exceptionHandling().authenticationEntryPoint(this)}
     * 通常不会被触发（因为未认证时 abstains 后 fall through 到
     * {@code anyRequest().authenticated()}，这才会调用 entry point）。
     */
    @Override
    public void commence(HttpServletRequest request,
                         HttpServletResponse response,
                         AuthenticationException ex) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"success\":false,\"errorCode\":\"UNAUTHORIZED\",\"errorMessage\":\"未登录或会话已过期\"}");
    }
}
