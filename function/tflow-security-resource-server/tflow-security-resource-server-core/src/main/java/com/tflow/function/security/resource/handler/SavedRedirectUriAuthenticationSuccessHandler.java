package com.tflow.function.security.resource.handler;

import com.tflow.function.security.resource.strategy.SaveRedirectUriRedirectStrategy;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.util.StringUtils;

import java.io.IOException;

public class SavedRedirectUriAuthenticationSuccessHandler implements AuthenticationSuccessHandler {

    private final DefaultRedirectStrategy defaultRedirectStrategy = new DefaultRedirectStrategy();

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication) throws IOException, ServletException {
        HttpSession session = request.getSession(false);
        if (session == null) {
            defaultRedirectStrategy.sendRedirect(request, response, "/");
            return;
        }

        String redirectUri = (String) session.getAttribute(SaveRedirectUriRedirectStrategy.OAUTH_AFTER_AUTH_REDIRECT_URI_ATTRIBUTE);
        if (!StringUtils.hasText(redirectUri)) {
            defaultRedirectStrategy.sendRedirect(request, response, "/");
            return;
        }

        session.invalidate();
        defaultRedirectStrategy.sendRedirect(request, response, redirectUri);
    }
}
