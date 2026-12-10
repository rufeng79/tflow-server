package com.tflow.app.auth.server.config;

import com.tflow.app.auth.server.security.repository.DaoRegisteredClientRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.PropertyMapper;
import org.springframework.boot.security.oauth2.server.authorization.autoconfigure.servlet.OAuth2AuthorizationServerProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OAuth2AuthorizationServerProperties.class)
public class OAuth2AuthorizationServerConfiguration {

    /**
     * 授权服务器对外 URI（issuer）。由 application.yml 的 {@code oauth2.server.uri} 注入，
     * 对应环境变量 {@code OAUTH2_SERVER_URI}。
     */
    @Value("${oauth2.server.uri}")
    private String serverUri;

    @Bean
    AuthorizationServerSettings authorizationServerSettings() {
        PropertyMapper map = PropertyMapper.get();
        OAuth2AuthorizationServerProperties.Endpoint endpoint = new OAuth2AuthorizationServerProperties.Endpoint();
        OAuth2AuthorizationServerProperties.OidcEndpoint oidc = endpoint.getOidc();
        AuthorizationServerSettings.Builder builder = AuthorizationServerSettings.builder();
        map.from(serverUri).to(builder::issuer);
        map.from(false).to(builder::multipleIssuersAllowed);
        map.from(endpoint::getAuthorizationUri).to(builder::authorizationEndpoint);
        map.from(endpoint::getDeviceAuthorizationUri).to(builder::deviceAuthorizationEndpoint);
        map.from(endpoint::getDeviceVerificationUri).to(builder::deviceVerificationEndpoint);
        map.from(endpoint::getTokenUri).to(builder::tokenEndpoint);
        map.from(endpoint::getJwkSetUri).to(builder::jwkSetEndpoint);
        map.from(endpoint::getTokenRevocationUri).to(builder::tokenRevocationEndpoint);
        map.from(endpoint::getTokenIntrospectionUri).to(builder::tokenIntrospectionEndpoint);
        map.from(endpoint::getPushedAuthorizationRequestUri).to(builder::pushedAuthorizationRequestEndpoint);
        map.from(oidc::getLogoutUri).to(builder::oidcLogoutEndpoint);
        map.from(oidc::getClientRegistrationUri).to(builder::oidcClientRegistrationEndpoint);
        map.from(oidc::getUserInfoUri).to(builder::oidcUserInfoEndpoint);
        // 统一加 /api 前缀（与 docs/API.md 对齐）
        builder.authorizationEndpoint("/api/auth-server/oauth2/authorize")
                .tokenEndpoint("/api/auth-server/oauth2/token")
                .jwkSetEndpoint("/api/auth-server/oauth2/jwks")
                .tokenRevocationEndpoint("/api/auth-server/oauth2/revoke")
                .tokenIntrospectionEndpoint("/api/auth-server/oauth2/introspect")
                .pushedAuthorizationRequestEndpoint("/api/auth-server/oauth2/par")
                .deviceAuthorizationEndpoint("/api/auth-server/oauth2/device_authorization")
                .deviceVerificationEndpoint("/api/auth-server/oauth2/device_verification")
                .oidcUserInfoEndpoint("/api/auth-server/oauth2/userinfo")
                .oidcLogoutEndpoint("/api/auth-server/oauth2/connect/logout");
        return builder.build();
    }

    /**
     * 注册的客户端
     *
     * @return
     */
    @Bean
    RegisteredClientRepository registeredClientRepository() {
        return new DaoRegisteredClientRepository();
    }
}