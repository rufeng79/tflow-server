package com.tflow.function.openfeign.config;

import com.tflow.function.common.constant.TokenConstants;
import com.tflow.function.common.security.UserUtils;
import com.tflow.function.common.security.entity.AuthUser;
import com.tflow.function.common.yml.YamlPropertySourceFactory;
import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProvider;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.endpoint.DefaultOAuth2TokenRequestHeadersConverter;
import org.springframework.security.oauth2.client.endpoint.OAuth2ClientCredentialsGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientClientCredentialsTokenResponseClient;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.web.client.RestClient;


/**
 * Feign 全局配置 + 用户上下文透传拦截器。
 *
 * <p><b>{@code X-User-Context} header 内容：</b>当前用户的 {@code userId}
 * （{@link Long}）。来源两条互斥路径：
 * <ol>
 *   <li>用户态业务请求：principal 是 {@link AuthUser}（资源服务器
 *       {@code JwtAuthenticationAuthUserConverter} /
 *       {@code CurrentUserFilter} / {@code QrCodeAuthenticationFilter} /
 *       {@code ServiceAuthenticationFilter} 写入） → 读 {@code AuthUser.getUserId()}</li>
 *   <li>服务间调用里"代理当前用户"：principal 是
 *       {@link UserContextPrincipal}
 *       （{@code com.tflow.security.common.authentication.UserContextHolder#withUser(Long)}
 *       通过 try-with-resources 在 Feign 调用前写入） → 读 {@link UserContextPrincipal#userId()}</li>
 * </ol>
 *
 * <p><b>为什么传 {@code userId} 而不传 JWT 本身：</b>
 * <ul>
 *   <li>{@code X-User-Context} 只是标识"当前调用方是哪个用户"的下游传递信号，
 *       不应该承担"鉴权"职责（鉴权走 {@code Authorization: Bearer}）</li>
 *   <li>避免把 JWT token value 散落到下游的多个服务日志 / 链路追踪里
 *       （token 是凭据，散落增大泄漏面）</li>
 *   <li>下游若需要用户身份，直接读本 header 的 userId 即可，不必自己
 *       解析 JWT —— 下游的 JWT decoder 可以只用于校验自己收到的
 *       {@code Authorization} 头</li>
 * </ul>
 *
 * <p><b>跳过条件（不添加 {@code X-User-Context} 头）：</b>
 * <ul>
 *   <li>{@link SecurityContextHolder} 中没有 {@link Authentication}
 *       （未登录请求、定时任务、{@code @Async} 异步线程、应用启动期）</li>
 *   <li>{@code Authentication.getPrincipal()} 为 {@code null}</li>
 *   <li>principal 是其他类型（如 service-to-service 的
 *       {@code UsernamePasswordAuthenticationToken}，其 principal 是
 *       {@code cid} 字符串 / clientId；或 mock principal）——
 *       服务间调用本身没有"用户上下文",跳过；让链路自己走
 *       {@code client_credentials}</li>
 *   <li>AuthUser 的 {@code userId} 为 {@code null}（构造异常）</li>
 * </ul>
 *
 * <p><b>链路依赖：</b>调用方服务必须已登录或由上游安全过滤器链 /
 * {@code UserContextHolder.withUser(userId)} 填充了
 * {@code SecurityContextHolder}，否则 Feign 调用下游时会缺少
 * {@code X-User-Context} 头（下游按"无用户上下文"处理）。
 *
 * <p><b>为什么用 SecurityContextHolder 而不是 Feign 方法参数：</b>Feign
 * 方法参数 {@code @RequestHeader("X-User-Context") String xUserContext} 会让
 * 每个调用方都得记得"显式透传"，容易漏；统一由本拦截器从 SecurityContext 读
 * 一次，调用方无感。{@code UserContextHolder} 提供 try-with-resources
 * 语义保证线程复用时不会泄漏到下一个请求。
 */
@Configuration
@EnableFeignClients("com.tflow")
@PropertySource(value = "classpath:feign.yml", factory = YamlPropertySourceFactory.class)
public class FeignConfig {

    @Value("${oauth2.tenant.code}")
    private String tenantCode;

    @Bean
    OAuth2AuthorizedClientManager feignOAuth2AuthorizedClientManager(
            ClientRegistrationRepository clientRegistrationRepository,
            OAuth2AuthorizedClientService oAuth2AuthorizedClientService,
            RestClient restClient
    ) {
        AuthorizedClientServiceOAuth2AuthorizedClientManager clientManager = new AuthorizedClientServiceOAuth2AuthorizedClientManager(clientRegistrationRepository,
                oAuth2AuthorizedClientService);

        OAuth2AuthorizedClientProvider clientProvider = OAuth2AuthorizedClientProviderBuilder
                .builder()
                .clientCredentials(builder -> {
                    RestClientClientCredentialsTokenResponseClient tokenResponseClient = new RestClientClientCredentialsTokenResponseClient();
                    tokenResponseClient.setRestClient(restClient);
                    // 请求 Service token 的时候要传
                    tokenResponseClient.addHeadersConverter(new Converter<OAuth2ClientCredentialsGrantRequest, HttpHeaders>() {

                        private Converter<OAuth2ClientCredentialsGrantRequest, HttpHeaders> headersConverter = new DefaultOAuth2TokenRequestHeadersConverter<>();

                        @Override
                        public HttpHeaders convert(OAuth2ClientCredentialsGrantRequest source) {
                            HttpHeaders headers = headersConverter.convert(source);
                            headers.add(TokenConstants.FEIGN_TENANT_CODE_HEADER_NAME, tenantCode);

                            return headers;
                        }
                    });
                    builder.accessTokenResponseClient(tokenResponseClient);
                })
                .build();
        clientManager.setAuthorizedClientProvider(clientProvider);

        return clientManager;
    }

    @Bean
    @ConditionalOnClass(SecurityContext.class)
    public RequestInterceptor requestInterceptor() {
        return template -> {
            template.header(TokenConstants.FEIGN_TENANT_CODE_HEADER_NAME, tenantCode);

            AuthUser authUser = UserUtils.currentUser();
            if (authUser != null) {
                template.header(TokenConstants.USER_CONTEXT_HEADER_NAME, authUser.getUserId() + "");
                template.header(TokenConstants.TENANT_ID_HEADER_NAME, authUser.getTenantId() + "");
            }
        };
    }
}
