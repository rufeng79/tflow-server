package com.tflow.function.security.resource.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

import java.io.IOException;

import static com.tflow.function.common.constant.TokenConstants.REFRESH_TOKEN_ATTR_NAME;
import static com.tflow.function.security.resource.resolver.AttributeBearerTokenResolver.BEARER_TOKEN_ATTR_NAME;


public class CookieTokenToAttributeFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        Cookie accessToken = WebUtils.getCookie(request, "access_token");
        Cookie refreshToken = WebUtils.getCookie(request, "refresh_token");

        if (accessToken != null) {
            request.setAttribute(BEARER_TOKEN_ATTR_NAME, accessToken.getValue());
        }

        if (refreshToken != null) {
            request.setAttribute(REFRESH_TOKEN_ATTR_NAME, refreshToken.getValue());
        }
        filterChain.doFilter(request, response);
    }
}
