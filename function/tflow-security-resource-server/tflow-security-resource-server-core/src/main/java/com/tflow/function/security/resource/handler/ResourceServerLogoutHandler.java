package com.tflow.function.security.resource.handler;


import com.tflow.app.auth.api.feign.AuthServerLogoutFeignClient;
import com.tflow.function.common.constant.TokenConstants;
import com.tflow.function.common.struct.Result;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.web.util.WebUtils;

import static com.tflow.web.utils.WebUtils.clearCookie;

@RequiredArgsConstructor
public class ResourceServerLogoutHandler implements LogoutHandler {

    private static final Logger log = LoggerFactory.getLogger(ResourceServerLogoutHandler.class);

    /**
     * refresh token cookie 名，与 {@code CookieOAuth2AuthorizedClientRepository#COOKIE_NAME} 约定。
     */
    private static final String REFRESH_TOKEN_COOKIE_NAME = "refresh_token";

    /**
     * Cookie 共享域（例如 {@code tflow.com}）。由 application.yml 的 {@code oauth2.cookie.domain} 注入，
     * 对应环境变量 {@code COOKIE_DOMAIN}。
     */
    private final String cookieDomain;

    private final AuthServerLogoutFeignClient authServerLogoutFeignClient;

    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, @Nullable Authentication authentication) {
        // 2. 让 auth-server 撤销服务端授权（删 oauth2_authorization 表行）。
        //    优先从 cookie 读（web 端标准场景），取不到再退到 request attribute
        //    （被 AuthorizationHeaderTokenToAttributeFilter 提前写好的 header 路径）。
        String refreshToken = readRefreshToken(request);
        Result<Void> result = authServerLogoutFeignClient.logoutInternal(refreshToken);
        if (!result.isSuccess()) {
            response.setStatus(HttpStatus.INTERNAL_SERVER_ERROR.value());
            return;
        }

        // 1. 清本地 cookie
        clearCookie(response, "access_token", "/", cookieDomain);
        clearCookie(response, REFRESH_TOKEN_COOKIE_NAME, "/", cookieDomain);
        clearCookie(response, REFRESH_TOKEN_COOKIE_NAME, "/api/logout", cookieDomain);
        clearCookie(response, REFRESH_TOKEN_COOKIE_NAME, "/api/refreshToken", cookieDomain);
    }

    /**
     * 读 refresh token：cookie 优先 → request attribute 兜底。
     */
    private static String readRefreshToken(HttpServletRequest request) {
        var cookie = WebUtils.getCookie(request, REFRESH_TOKEN_COOKIE_NAME);
        if (cookie != null) {
            return cookie.getValue();
        }
        Object attr = request.getAttribute(TokenConstants.REFRESH_TOKEN_ATTR_NAME);
        return (attr instanceof String s) ? s : null;
    }
}