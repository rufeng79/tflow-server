package com.tflow.function.security.resource.repository;

import com.tflow.function.common.struct.Result;
import com.tflow.function.common.utils.ResponseUtils;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.Map;

@RequiredArgsConstructor
public class CookieOAuth2AuthorizedClientRepository implements OAuth2AuthorizedClientRepository {

    private final String appName;
    private final String domain;
    private final JsonMapper jsonMapper;

    @Override
    public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(String clientRegistrationId, Authentication principal, HttpServletRequest request) {
        return null;
    }

    @SneakyThrows
    @Override
    public void saveAuthorizedClient(OAuth2AuthorizedClient authorizedClient, Authentication principal, HttpServletRequest request, HttpServletResponse response) {
        OAuth2AccessToken accessToken = authorizedClient.getAccessToken();

        Boolean mobile = (Boolean) request.getAttribute("mobile");
        if (mobile == null || !mobile) {
            Cookie accessCookie = new Cookie("access_token", accessToken.getTokenValue());
            if (StringUtils.hasText(domain)) {
                accessCookie.setDomain(domain);
            }
            accessCookie.setPath("/");
//        accessCookie.setSecure(true);
            accessCookie.setHttpOnly(true);

            response.addCookie(accessCookie);
        }


        OAuth2RefreshToken refreshToken = authorizedClient.getRefreshToken();
        if (refreshToken != null && (mobile == null || !mobile)) {
            Cookie refreshLogoutCookie = new Cookie("refresh_token", refreshToken.getTokenValue());
            if (StringUtils.hasText(domain)) {
                refreshLogoutCookie.setDomain(domain);
            }
            refreshLogoutCookie.setPath("/api/" + appName + "/logout");
//            refreshCookie.setSecure(true);
            refreshLogoutCookie.setHttpOnly(true);

            response.addCookie(refreshLogoutCookie);

            Cookie refreshCookie = new Cookie("refresh_token", refreshToken.getTokenValue());
            if (StringUtils.hasText(domain)) {
                refreshCookie.setDomain(domain);
            }
            refreshCookie.setPath("/api/" + appName + "/refreshToken");
//            refreshCookie.setSecure(true);
            refreshCookie.setHttpOnly(true);

            response.addCookie(refreshCookie);
        }

        Map<String, Object> tokenResponse = new LinkedHashMap<>();
        tokenResponse.put("access_token", accessToken.getTokenValue());
        tokenResponse.put("token_type", OAuth2AccessToken.TokenType.BEARER.getValue());
        if (refreshToken != null) {
            tokenResponse.put("refresh_token", refreshToken.getTokenValue());
        }

        Result<Map<String, Object>> result = Result.ok(tokenResponse);
        ResponseUtils.writeJson(response, jsonMapper, result);
    }

    @Override
    public void removeAuthorizedClient(String clientRegistrationId, Authentication principal, HttpServletRequest request, HttpServletResponse response) {

    }
}
