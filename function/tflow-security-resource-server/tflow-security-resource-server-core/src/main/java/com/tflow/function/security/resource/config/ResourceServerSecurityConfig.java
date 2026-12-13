package com.tflow.function.security.resource.config;


import com.tflow.function.security.resource.authorize.factory.ApiAuthorizationManagerFactory;
import com.tflow.function.security.resource.client.ResourceServerClients;
import com.tflow.function.security.resource.converter.JwtAuthenticationAuthUserConverter;
import com.tflow.function.security.resource.converter.ServiceAuthenticationConverter;
import com.tflow.function.security.resource.customizer.InternalSecurityCustomizer;
import com.tflow.function.security.resource.customizer.ResourceServerSecurityCustomizer;
import com.tflow.function.security.resource.filter.AuthorizationHeaderTokenToAttributeFilter;
import com.tflow.function.security.resource.filter.CookieTokenToAttributeFilter;
import com.tflow.function.security.resource.filter.CurrentUserFilter;
import com.tflow.function.security.resource.filter.FrontEndLoginFilter;
import com.tflow.function.security.resource.filter.InternalAuthenticationFilter;
import com.tflow.function.security.resource.filter.MenuTreeFilter;
import com.tflow.function.security.resource.filter.PermissionCheckFilter;
import com.tflow.function.security.resource.filter.RefreshTokenFilter;
import com.tflow.function.security.resource.filter.TenantAwareFilter;
import com.tflow.function.security.resource.filter.TenantCodeHeaderFilter;
import com.tflow.function.security.resource.handler.ResourceServerLogoutHandler;
import com.tflow.function.security.resource.handler.SavedRedirectUriAuthenticationSuccessHandler;
import com.tflow.function.security.resource.interceptor.TenantCodeInterceptor;
import com.tflow.function.security.resource.repository.CookieOAuth2AuthorizedClientRepository;
import com.tflow.function.security.resource.resolver.AttributeBearerTokenResolver;
import com.tflow.function.security.resource.resolver.TenantAwareAuthorizationRequestResolver;
import com.tflow.function.security.resource.strategy.SaveRedirectUriRedirectStrategy;
import com.tflow.function.security.resource.tenant.FeignTenantBlacklist;
import com.tflow.function.security.resource.tenant.TenantBlacklist;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authorization.AuthorizationManagerFactory;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.LogoutConfigurer;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.logout.LogoutFilter;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/**
 * 资源服务器的安全配置。
 *
 * <p><b>这套配置对内部 / 外部部署是一样的</b>，只有三处取值不同，都由模块提供的
 * Bean 注入，这里不出现任何「内部还是外部」的分支：
 * <ul>
 *   <li>{@link ResourceServerClients} —— 调 sys-server / auth-server 走哪套 Feign 入口</li>
 *   <li>{@link OAuth2ServerEndpoints} —— 授权服务器地址怎么拼</li>
 *   <li>{@link TenantAwareAuthorizationRequestResolver} —— 登录到哪个商户</li>
 * </ul>
 * 部署形态上真正不同、且留在各模块里的，只有内部模块多出来的
 * {@code /external/**} 过滤链和走服务发现的 RestClient / RestTemplate。
 */
@Configuration
public class ResourceServerSecurityConfig {

    /**
     * 当前资源服务器的应用名 —— 同时就是本进程的 OAuth client_id 字符串，
     * 鉴权时用它把权限查询限定到本 client 范围。
     */
    @Value("${spring.application.name}")
    private String appName;
    @Value("${oauth2.tenant.code}")
    private String tenantCode;

    /**
     * Cookie 共享域。由 application.yml 的 {@code oauth2.cookie.domain} 注入，
     * 对应环境变量 {@code COOKIE_DOMAIN}。
     */
    @Value("${oauth2.cookie.domain:}")
    private String cookieDomain;

    @Autowired
    private JwtDecoder jwtDecoder;


    @Bean
    public RestClient oauth2RestClient() {
        return RestClient.builder()
                .requestInterceptor(new TenantCodeInterceptor(tenantCode))
                .configureMessageConverters((messageConverters) -> {
                    messageConverters.addCustomConverter(new FormHttpMessageConverter());
                    messageConverters.addCustomConverter(new OAuth2AccessTokenResponseHttpMessageConverter());
                })
                .defaultStatusHandler(new OAuth2ErrorResponseErrorHandler())
                .build();
    }

    /**
     * 处理其他的需要鉴权的端点
     *
     * @param http
     * @return
     */
    @Bean
    @Order(SecurityFilterProperties.BASIC_AUTH_ORDER)
    SecurityFilterChain securityFilterChain(HttpSecurity http,
                                            JsonMapper jsonMapper,
                                            ClientRegistrationRepository clientRegistrationRepository,
                                            RestClient restClient,
                                            ResourceServerClients clients,
                                            ObjectProvider<TenantBlacklist> tenantBlacklistProvider,
                                            List<ResourceServerSecurityCustomizer> customizers,
                                            JwtDecoderFactory<ClientRegistration> jwtDecoderFactory,
                                            OAuth2ServerEndpoints endpoints,
                                            TenantAwareAuthorizationRequestResolver authorizationRequestResolver
    ) {

        http.csrf(AbstractHttpConfigurer::disable);

        http.securityMatcher(AnyRequestMatcher.INSTANCE);

        // oauth2
        http.authorizeHttpRequests(authorize -> {
                    // 所有接口都要已登录。
                    // 原来这里还有一道 ApiHttpAuthorizationManager（校验「能访问本应用」的
                    // client:{appName}:access 权限码），现在权限按 client 严格隔离
                    // （permission.client_id），方法级 @PreAuthorize 天然落在本 client
                    // 作用域内，那道合成权限码的概念已删除，闸门随之去掉。
                    authorize.anyRequest().authenticated();
                })
                .oauth2Login(oAuth2LoginConfigurer -> {
                    oAuth2LoginConfigurer.securityContextRepository(new NullSecurityContextRepository()); // 不需要 Security Context Repository，我们是存到 Cookie 里面的
                    oAuth2LoginConfigurer.successHandler(new SavedRedirectUriAuthenticationSuccessHandler()); // 重定向到之前访问的 URL

                    // 在重定向到 Authorization Server 之前，保存之前访问的 URL -->  Authorization Server
                    oAuth2LoginConfigurer.authorizationEndpoint(authorizationEndpointConfigurer -> {
                        authorizationEndpointConfigurer.authorizationRedirectStrategy(new SaveRedirectUriRedirectStrategy())
                                .authorizationRequestResolver(authorizationRequestResolver)
                                .baseUri("/api/auth-server/oauth2/authorization")
                        ;
                    });
                    oAuth2LoginConfigurer.redirectionEndpoint(redirection -> redirection.baseUri("/api/" + appName + "/login/oauth2/code/*")); // OAuth2 回调地址加 /api 前缀（与 docs/API.md 对齐） Resource Server <--

                    RestClientAuthorizationCodeTokenResponseClient tokenResponseClient = new RestClientAuthorizationCodeTokenResponseClient();
                    tokenResponseClient.setRestClient(restClient);

                    oAuth2LoginConfigurer.tokenEndpoint(configurer -> configurer.accessTokenResponseClient(tokenResponseClient));
                })
                .securityContext(securityContextConfigurer -> securityContextConfigurer.securityContextRepository(new NullSecurityContextRepository())) // 不需要 Security Context Repository，我们是存到 Cookie 里面的
                .oauth2ResourceServer(resourceServerConfigurer -> {
                    resourceServerConfigurer.jwt(jwtConfigurer -> {
                                jwtConfigurer.jwkSetUri(endpoints.jwkSetUri())
                                        .decoder(jwtDecoder)
                                        .jwtAuthenticationConverter(new JwtAuthenticationAuthUserConverter())
                                ;
                            })
                            .bearerTokenResolver(new AttributeBearerTokenResolver()) // 解析我们保存到 request attribute 里面的 Token
                    ;
                })
        ;


        http.exceptionHandling(configurer -> {
            configurer.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)); // 未登录返回 401
        });

        ClientRegistration clientRegistration = clientRegistrationRepository.findByRegistrationId(appName);


        http.addFilterBefore(new AuthorizationHeaderTokenToAttributeFilter(), BearerTokenAuthenticationFilter.class) // 从 Authorization: Bearer header 解析 Token 放到 request attribute（移动端 / API 调用方）
                .addFilterBefore(new CookieTokenToAttributeFilter(), BearerTokenAuthenticationFilter.class) // 从 Cookie 里面解析 Access Token 放到 request attribute（web 兜底）
                .addFilterBefore(new RefreshTokenFilter(appName, restClient, clientRegistration, auth2AuthorizedClientRepository(jsonMapper), jwtDecoderFactory, tenantCode), BearerTokenAuthenticationFilter.class) // 刷新 Token
                .addFilterAfter(new FrontEndLoginFilter(appName), LogoutFilter.class) // 前端统一调用的登录接口，会带上之前访问的 URL
                .addFilterAfter(new TenantAwareFilter(tenantBlacklist(tenantBlacklistProvider, clients), jsonMapper), AuthorizationFilter.class)
                .addFilterAfter(new CurrentUserFilter(appName, jsonMapper, clients.user()), AuthorizationFilter.class) // 查询当前用户信息
                .addFilterAfter(new MenuTreeFilter(appName, jsonMapper, clients.permission()), AuthorizationFilter.class) // 当前用户菜单树（GET /api/{appName}/menus）
                .addFilterAfter(new PermissionCheckFilter(appName, jsonMapper, clients.permission(), appName), AuthorizationFilter.class) // 批量权限校验（docs/API.md §6.9）
        ;

        // 登出后清理掉 Token 对应的 Cookie + Feign 调 auth-server 撤销服务端授权
        http.removeConfigurer(LogoutConfigurer.class);
        LogoutFilter logoutFilter = new LogoutFilter(new HttpStatusReturningLogoutSuccessHandler(),
                new ResourceServerLogoutHandler(cookieDomain, clients.authServerLogout()));
        logoutFilter.setFilterProcessesUrl("/api/" + appName + "/logout");
        http.addFilterAfter(logoutFilter, BearerTokenAuthenticationFilter.class);

        http.addFilterBefore(new TenantCodeHeaderFilter(), LogoutFilter.class);

        customizers.forEach(customizer -> customizer.customize(http));

        return http.build();
    }


    /**
     * 商户黑名单实现。
     *
     * <p>sys-server 自己会注册一个直读本地缓存的 bean（见 sys-server 的
     * {@code TenantBlacklistConfig}），避免每个请求都「自己调自己」多一跳；
     * 其它资源服务器没有这个 bean，退回走 sys-server 内部接口。
     */
    private TenantBlacklist tenantBlacklist(ObjectProvider<TenantBlacklist> provider,
                                            ResourceServerClients clients) {
        return provider.getIfAvailable(() -> new FeignTenantBlacklist(clients.tenant()));
    }

    @Bean
    @Primary
    AuthenticationManager internalAuthenticationManager(JwtDecoder jwtDecoder) {
        JwtAuthenticationProvider provider = new JwtAuthenticationProvider(jwtDecoder);
        provider.setJwtAuthenticationConverter(new ServiceAuthenticationConverter());
        return new ProviderManager(provider);
    }

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE + 10)
    SecurityFilterChain internalSecurityFilterChain(HttpSecurity http,
                                                    @Qualifier("internalAuthenticationManager") AuthenticationManager internalAuthenticationManager,
                                                    List<InternalSecurityCustomizer> internalSecurityCustomizers
    ) throws Exception {
        http.securityMatcher("/internal/**");
        http.csrf(AbstractHttpConfigurer::disable);
        http.authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated());
        http.exceptionHandling(ex -> ex.authenticationEntryPoint(
                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));

        // 替换 oauth2ResourceServer() DSL 自带的 BearerTokenAuthenticationFilter
        // —— 我们自己控制 Authentication 类型（ServiceAuthentication 而非 JwtAuthenticationToken）
        // 和用户上下文（X-User-Context）解析。
        // userServiceFeignClient 直接注入：filter 从当前请求的 X-User-Context 头解析 userId 后，
        // 经 Feign 查 username 填回 SecurityContextHolder 的 AuthUser。
        http.addFilterBefore(new InternalAuthenticationFilter(internalAuthenticationManager),
                BearerTokenAuthenticationFilter.class);

        internalSecurityCustomizers.forEach(item -> item.customize(http));

        return http.build();
    }

    /**
     * HTTP 请求验证的 AuthorizationManager
     *
     * @return
     */
    @Bean
    @ConditionalOnMissingBean
    public AuthorizationManagerFactory<Object> authorizationManagerFactory(ResourceServerClients clients) {
        return new ApiAuthorizationManagerFactory<>(appName, clients.permission());
    }

    /**
     * 将返回的 Access Token 和 Refresh Token 放到 Cookie 里面
     *
     * @return
     */
    @Bean
    public OAuth2AuthorizedClientRepository auth2AuthorizedClientRepository(JsonMapper jsonMapper) {
        return new CookieOAuth2AuthorizedClientRepository(appName, cookieDomain, jsonMapper);
    }
}
