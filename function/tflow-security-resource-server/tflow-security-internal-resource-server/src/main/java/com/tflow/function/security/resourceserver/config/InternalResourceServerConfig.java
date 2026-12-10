package com.tflow.function.security.resourceserver.config;

import com.tflow.app.auth.api.feign.AuthServerLogoutFeignClient;
import com.tflow.app.sys.api.feign.DataPermFeignClient;
import com.tflow.app.sys.api.feign.DeptFeignClient;
import com.tflow.app.sys.api.feign.PermissionFeignClient;
import com.tflow.app.sys.api.feign.TenantFeignClient;
import com.tflow.app.sys.api.feign.UserFeignClient;
import com.tflow.function.security.resource.client.ResourceServerClients;
import com.tflow.function.security.resource.config.OAuth2ServerEndpoints;
import com.tflow.function.security.resource.interceptor.TenantCodeInterceptor;
import com.tflow.function.security.resource.resolver.TenantAwareAuthorizationRequestResolver;
import com.tflow.function.security.resourceserver.converter.ExternalServiceAuthenticationConverter;
import com.tflow.function.security.resourceserver.filter.ExternalAuthenticationFilter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.function.Consumer;

/**
 * 内部部署形态下资源服务器额外需要的东西。
 *
 * <p>鉴权主链路（登录、Token 解析与刷新、菜单、权限校验、商户黑名单、数据权限）在
 * {@code tflow-security-resource-server-core} 里，内部和外部部署共用。
 * 这里只补三件「只有内部部署才有」的事：
 *
 * <ol>
 *   <li><b>走服务发现的 Feign 客户端</b> —— 内部调用目标是 {@code /internal/**}，
 *       由 Nacos 按服务名寻址，不写死域名；</li>
 *   <li><b>负载均衡的 RestClient / RestTemplate</b> —— 取 token、拉 JWKS 走
 *       {@code http://auth-server}，多实例时由 LoadBalancer 轮询。标 {@code @Primary}
 *       是为了让 core 里按类型注入的地方自动选中这两个；</li>
 *   <li><b>{@code /external/**} 过滤链</b> —— 本进程同时接受外部服务调用，
 *       用 {@code ExternalAuthentication} 作为 Authentication 类型。</li>
 * </ol>
 */
@Configuration
public class InternalResourceServerConfig {

    /**
     * 本进程的应用名，也是 OAuth client_id
     */
    @Value("${spring.application.name}")
    private String appName;

    /**
     * 内部服务间调用透传的商户编码
     */
    @Value("${oauth2.tenant.code}")
    private String tenantCode;

    /**
     * 内部部署的授权服务器有两个地址：浏览器跳转用 {@code oauth2.server.uri}
     * （用户可达的域名），服务间调用用 {@code oauth2.server.host}（服务名）。
     */
    @Value("${oauth2.server.uri}")
    private String serverUri;

    @Value("${oauth2.server.host}")
    private String serverHost;

    /**
     * 内部调用统一走 {@code /internal/**} 入口
     */
    @Bean
    public ResourceServerClients resourceServerClients(UserFeignClient userFeignClient,
                                                       PermissionFeignClient permissionFeignClient,
                                                       TenantFeignClient tenantFeignClient,
                                                       AuthServerLogoutFeignClient authServerLogoutFeignClient,
                                                       DataPermFeignClient dataPermFeignClient,
                                                       DeptFeignClient deptFeignClient) {
        return new ResourceServerClients(
                authServerLogoutFeignClient,
                permissionFeignClient,
                userFeignClient,
                tenantFeignClient,
                dataPermFeignClient,
                deptFeignClient);
    }

    @Bean
    public OAuth2ServerEndpoints oauth2ServerEndpoints() {
        return new OAuth2ServerEndpoints(serverUri, "http://" + serverHost);
    }

    /**
     * 登录到哪个商户，由每次请求解析出来的商户决定（{@code TenantAwareFilter} 按 Host 头写入），
     * 取不到就不带参数 —— 3 个参数的构造函数就是这个语义。
     */
    @Bean
    public TenantAwareAuthorizationRequestResolver tenantAwareAuthorizationRequestResolver(
            ClientRegistrationRepository clientRegistrationRepository) {
        return new TenantAwareAuthorizationRequestResolver(clientRegistrationRepository, appName, tenantCode);
    }

    /**
     * 走服务发现的 RestTemplate —— {@code JwtDecoder} 拉 JWKS 用它
     */
    @Bean
    @ConditionalOnClass(name = "org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor")
    @Primary
    @LoadBalanced
    public RestTemplate oauth2LBRestTemplate() {
        return new RestTemplate();
    }

    /**
     * 走服务发现的 RestClient —— 授权码换 token、刷新 token 用它
     */
    @ConditionalOnClass(name = "org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor")
    @Configuration
    static class LoadBalancedRestClientConfig {
        @Bean
        @Primary
        public RestClient oauth2LBRestClient(LoadBalancerInterceptor loadBalancerInterceptor,
                                             @Value("${oauth2.tenant.code}") String tenantCode) {
            return RestClient.builder()
                    .requestInterceptors(new Consumer<List<ClientHttpRequestInterceptor>>() {
                        @Override
                        public void accept(List<ClientHttpRequestInterceptor> clientHttpRequestInterceptors) {
                            clientHttpRequestInterceptors.add(loadBalancerInterceptor);
                            clientHttpRequestInterceptors.add(new TenantCodeInterceptor(tenantCode));
                        }
                    })
                    .configureMessageConverters((messageConverters) -> {
                        messageConverters.addCustomConverter(new FormHttpMessageConverter());
                        messageConverters.addCustomConverter(new OAuth2AccessTokenResponseHttpMessageConverter());
                    })
                    .defaultStatusHandler(new OAuth2ErrorResponseErrorHandler())
                    .build();
        }
    }

    @Bean
    AuthenticationManager externalAuthenticationManager(JwtDecoder jwtDecoder) {
        JwtAuthenticationProvider provider = new JwtAuthenticationProvider(jwtDecoder);
        provider.setJwtAuthenticationConverter(new ExternalServiceAuthenticationConverter());
        return new ProviderManager(provider);
    }

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE + 11)
    SecurityFilterChain externalSecurityFilterChain(HttpSecurity http,
                                                    @Qualifier("externalAuthenticationManager") AuthenticationManager externalAuthenticationManager) throws Exception {
        http.securityMatcher("/external/**");
        http.csrf(AbstractHttpConfigurer::disable);
        http.authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated());
        http.exceptionHandling(ex -> ex.authenticationEntryPoint(
                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));

        // 替换 oauth2ResourceServer() DSL 自带的 BearerTokenAuthenticationFilter
        // —— 我们自己控制 Authentication 类型（ExternalAuthentication 而非 JwtAuthenticationToken）
        // 和用户上下文（X-User-Context）解析。
        http.addFilterBefore(new ExternalAuthenticationFilter(externalAuthenticationManager),
                BearerTokenAuthenticationFilter.class);
        return http.build();
    }
}
