package com.tflow.function.security.resource.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

public class FrontEndLoginFilter extends OncePerRequestFilter {

    public static final String REDIRECT_URI = "redirect_uri";

    private final String appName;

    private final RequestMatcher requestMatcher;

    private final DefaultRedirectStrategy redirectStrategy = new DefaultRedirectStrategy();

    public FrontEndLoginFilter(String appName) {
        this.appName = appName;
        this.requestMatcher = PathPatternRequestMatcher.withDefaults()
                .matcher(HttpMethod.GET, "/api/" + appName + "/login");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        if (!this.requestMatcher.matches(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        String redirectUri = request.getParameter(REDIRECT_URI);
        if (!redirectUri.startsWith("/")) {
            throw new RuntimeException("invalid uri");
        }

        redirectStrategy.sendRedirect(request, response, "/api/" + appName + "/oauth2/authorization/spring?" + REDIRECT_URI + "=" + redirectUri);
    }
}
