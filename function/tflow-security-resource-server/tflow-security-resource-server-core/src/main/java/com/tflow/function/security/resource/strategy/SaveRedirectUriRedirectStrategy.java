package com.tflow.function.security.resource.strategy;

import com.tflow.function.security.resource.filter.FrontEndLoginFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.util.StringUtils;

import java.io.IOException;

/**
 * 保存之前请求的 redirect_uri 后重定向到 oauth2 的登录页
 */
public class SaveRedirectUriRedirectStrategy extends DefaultRedirectStrategy {

    public static final String OAUTH_AFTER_AUTH_REDIRECT_URI_ATTRIBUTE = "oauth_after_auth_redirect_uri";

    @Override
    public void sendRedirect(HttpServletRequest request, HttpServletResponse response, String url) throws IOException {
        HttpSession session = request.getSession(false);
        if (session == null) {
            super.sendRedirect(request, response, url);
            return;
        }

        String redirectUri = request.getParameter(FrontEndLoginFilter.REDIRECT_URI);
        if (!StringUtils.hasText(redirectUri)) {
            super.sendRedirect(request, response, url);
            return;
        }

        session.setAttribute(OAUTH_AFTER_AUTH_REDIRECT_URI_ATTRIBUTE, redirectUri);
        super.sendRedirect(request, response, url);
    }
}
