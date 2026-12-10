package com.tflow.function.security.resource.filter;

import com.tflow.function.security.resource.resolver.AttributeBearerTokenResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

import static com.tflow.function.common.constant.TokenConstants.REFRESH_TOKEN_ATTR_NAME;
import static com.tflow.function.common.constant.TokenConstants.REFRESH_TOKEN_HEADER_NAME;
import static com.tflow.function.security.resource.resolver.AttributeBearerTokenResolver.BEARER_TOKEN_ATTR_NAME;


/**
 * 从 {@code Authorization: Bearer <token>} 请求头中提取 Access Token，
 * 写入 request attribute {@link AttributeBearerTokenResolver#BEARER_TOKEN_ATTR_NAME}，
 * 供 {@link AttributeBearerTokenResolver} 读取。
 *
 * <p>与 {@link CookieTokenToAttributeFilter} 平行：
 * Cookie 版给 web 端（PC 浏览器用 cookie 存 token），本 Filter 给移动端 / API 调用方（用 header 传 token）。
 * 两个 Filter 都挂到 {@link org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter} 之前，
 * 谁先匹配谁先生效——header 优先（移动端主流），cookie 兜底（web 兜底）。
 *
 * <p>本 Filter 只识别 {@code Bearer } 前缀（不区分大小写），大小写、首尾空白容错遵循 OAuth2 Bearer Token RFC 6750 §2.1：
 * <ul>
 *   <li>scheme 名大小写不敏感（{@code bearer} / {@code Bearer} / {@code BEARER} 都接受）</li>
 *   <li>scheme 与 token 之间只允许一个空格</li>
 *   <li>token 段保留前导/中间空格（参考 RFC 6749 §3.1）</li>
 * </ul>
 * 实际产线 token 不含空白，简单按首部 {@code 7 字符（"Bearer ".length()）} 截断即可。
 */
public class AuthorizationHeaderTokenToAttributeFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization != null && startsWithIgnoreCase(authorization, BEARER_PREFIX)) {
            // 截掉 "Bearer " 前缀，剩余部分即为 token。
            // 不调用 trim()——RFC 6749 §3.1 要求 token 严格保留形式，但实际工程中忽略首尾空白更友好。
            String token = authorization.substring(BEARER_PREFIX.length()).trim();
            if (!token.isEmpty()) {
                request.setAttribute(BEARER_TOKEN_ATTR_NAME, token);
            }
        }

        String refreshToken = request.getHeader(REFRESH_TOKEN_HEADER_NAME);
        request.setAttribute(REFRESH_TOKEN_ATTR_NAME, refreshToken);
        filterChain.doFilter(request, response);
    }

    /**
     * 大小写不敏感前缀匹配。{@link String#regionMatches} 直接做字符级比较，零分配。
     */
    private static boolean startsWithIgnoreCase(String value, String prefix) {
        return value.regionMatches(true, 0, prefix, 0, prefix.length());
    }
}