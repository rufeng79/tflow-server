package com.tflow.function.security.resource.config;

import com.tflow.function.security.resource.repository.MyInMemoryClientRegistrationRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.client.RestTemplate;

/**
 * 资源服务器侧的 OAuth2 客户端装配。
 *
 * <p>授权服务器的地址不在这里写死 —— 由各模块注册的 {@link OAuth2ServerEndpoints}
 * 注入，内部部署和外部部署只是地址不同，注册、解码、验签的流程完全一致。
 */
@Configuration
public class OAuth2ClientConfigurations {


    @Value("${spring.application.name}")
    private String appName;

    @Value("${oauth2.client.secret}")
    private String clientSecret;

    @Value("${oauth2.client.domain}")
    private String clientDomain;

    @Bean
    ClientRegistrationRepository clientRegistrationRepository(OAuth2ServerEndpoints endpoints) {

        ClientRegistration codeRegistration = ClientRegistration
                .withRegistrationId("spring")
                .clientId(appName)
                .clientSecret(clientSecret)
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("https://" + clientDomain + "/api/" + appName + "/login/oauth2/code/" + appName)
                .scope("openid", "read", "write")
                .authorizationUri(endpoints.authorizationUri())
                .tokenUri(endpoints.tokenUri())
                .jwkSetUri(endpoints.jwkSetUri())
                .clientName("Spring")
                .build();

        ClientRegistration clientRegistration = ClientRegistration
                .withRegistrationId(appName)
                .clientId(appName)
                .clientSecret(clientSecret)
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .redirectUri("https://" + clientDomain + "/api/" + appName + "/login/oauth2/code/" + appName)
                .scope("openid", "read", "write")
                .authorizationUri(endpoints.authorizationUri())
                .tokenUri(endpoints.tokenUri())
                .jwkSetUri(endpoints.jwkSetUri())
                .clientName("Spring")
                .build();

        return new MyInMemoryClientRegistrationRepository(clientDomain, appName, codeRegistration, clientRegistration);
    }

    @Bean
    public RestTemplate oauth2RestTemplate() {
        return new RestTemplate();
    }

    /**
     * 资源服务器的 JwtDecoder —— 通过 {@code jwk-set-uri} 从授权服务器拉公钥。
     *
     * <p>仅在没有其他 {@link JwtDecoder} bean 时注册，避免与授权服务器侧的
     * {@code JwtConfiguration#jwtDecoder}（基于本地 JWK source）冲突。在
     * {@code tflow-auth} 这种同时依赖两个模块的场景下，
     * 让授权服务器侧的本地 decoder 优先生效（无需远程 HTTP 拉 JWKS，更稳定）。
     *
     * <p><b>{@code @Primary} 的 RestTemplate 会赢：</b>内部模块注册了带负载均衡的
     * {@code oauth2LBRestTemplate}，这里按类型取到的就是它，从而让 JWKS 请求走服务发现。
     */
    @Bean
    @ConditionalOnMissingBean(JwtDecoder.class)
    public JwtDecoder jwtDecoder(RestTemplate restTemplate, OAuth2ServerEndpoints endpoints) {
        return NimbusJwtDecoder.withJwkSetUri(endpoints.jwkSetUri())
                .restOperations(restTemplate)
                .build();
    }

    @Bean
    @ConditionalOnMissingBean(JwtDecoderFactory.class)
    public JwtDecoderFactory<ClientRegistration> jwtDecoderFactory(RestTemplate restTemplate,
                                                                  OAuth2ServerEndpoints endpoints) {
        return new JwtDecoderFactory<ClientRegistration>() {
            @Override
            public JwtDecoder createDecoder(ClientRegistration context) {
                return NimbusJwtDecoder.withJwkSetUri(endpoints.jwkSetUri())
                        .restOperations(restTemplate)
                        .build();
            }
        };
    }
}
