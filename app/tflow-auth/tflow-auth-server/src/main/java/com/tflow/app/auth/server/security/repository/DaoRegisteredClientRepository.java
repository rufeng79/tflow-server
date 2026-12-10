package com.tflow.app.auth.server.security.repository;

import com.tflow.app.auth.server.context.FeignTenantContextHolder;
import com.tflow.app.auth.server.entity.SysOAuthClient;
import com.tflow.app.auth.server.service.SysOAuthClientService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class DaoRegisteredClientRepository implements RegisteredClientRepository {

    @Autowired
    private SysOAuthClientService sysOAuthClientService;

    @Override
    public void save(RegisteredClient registeredClient) {
        // 暂不实现
    }

    @Override
    public RegisteredClient findById(String id) {
        return findByClientId(id);
    }

    @Override
    public RegisteredClient findByClientId(String clientId) {
        SysOAuthClient client = sysOAuthClientService.getByClientId(FeignTenantContextHolder.getTenantId(), clientId);
        if (client == null) {
            return null;
        }

        Set<String> scopes = parseStringToSet(client.getScope());
        Duration accessTokenTimeToLive = client.getAccessTokenValidity() != null ?
                Duration.ofSeconds(client.getAccessTokenValidity()) : Duration.ofHours(1);
        Duration refreshTokenTimeToLive = (client.getRefreshTokenValidity() != null && client.getRefreshTokenValidity() > 0) ?
                Duration.ofSeconds(client.getRefreshTokenValidity()) : Duration.ofDays(30);

        ClientSettings.Builder clientBuilder = ClientSettings.builder();
        clientBuilder.requireAuthorizationConsent(false);

        TokenSettings.Builder tokenBuilder = TokenSettings.builder();
        tokenBuilder.accessTokenTimeToLive(accessTokenTimeToLive);
        tokenBuilder.refreshTokenTimeToLive(refreshTokenTimeToLive);
        tokenBuilder.reuseRefreshTokens(true);

        RegisteredClient.Builder builder = RegisteredClient.withId(client.getClientId())
                .clientId(client.getClientId())
                .clientSecret(client.getClientSecret())
                .scopes(s -> s.addAll(scopes))
                .clientSettings(clientBuilder.build())
                .tokenSettings(tokenBuilder.build());

        // 解析 clientAuthenticationMethods，默认为 client_secret_basic
        Set<ClientAuthenticationMethod> authMethods = parseClientAuthenticationMethods(client.getClientSecret());
        authMethods.forEach(builder::clientAuthenticationMethod);

        // 解析 authorizationGrantTypes
        Set<AuthorizationGrantType> grantTypes = parseAuthorizationGrantTypes(client.getAuthorizedGrantTypes());
        grantTypes.forEach(builder::authorizationGrantType);

        // 解析 redirectUris
        Set<String> redirectUriSet = parseStringToSet(client.getRedirectUri());
        redirectUriSet.forEach(builder::redirectUri);

        return builder.build();
    }

    private Set<String> parseStringToSet(String value) {
        Set<String> set = new HashSet<>();
        if (StringUtils.hasText(value)) {
            Arrays.stream(value.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .forEach(set::add);
        }
        return set;
    }

    private Set<ClientAuthenticationMethod> parseClientAuthenticationMethods(String clientSecret) {
        Set<ClientAuthenticationMethod> methods = new HashSet<>();
        // 暂时默认为 client_secret_basic
        methods.add(ClientAuthenticationMethod.CLIENT_SECRET_BASIC);
        return methods;
    }

    private Set<AuthorizationGrantType> parseAuthorizationGrantTypes(String authorizedGrantTypes) {
        Set<AuthorizationGrantType> grantTypes = new HashSet<>();
        if (StringUtils.hasText(authorizedGrantTypes)) {
            Arrays.stream(authorizedGrantTypes.split(","))
                    .map(String::trim)
                    .forEach(grantType -> {
                        switch (grantType) {
                            case "authorization_code":
                                grantTypes.add(AuthorizationGrantType.AUTHORIZATION_CODE);
                                break;
                            case "refresh_token":
                                grantTypes.add(AuthorizationGrantType.REFRESH_TOKEN);
                                break;
                            case "client_credentials":
                                grantTypes.add(AuthorizationGrantType.CLIENT_CREDENTIALS);
                                break;
                        }
                    });
        }
        return grantTypes;
    }
}
