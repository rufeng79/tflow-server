package com.tflow.function.security.externalresourceserver.config;

import com.tflow.app.auth.api.feign.external.ExternalAuthServerLogoutFeignClient;
import com.tflow.app.sys.api.feign.external.ExternalDataPermFeignClient;
import com.tflow.app.sys.api.feign.external.ExternalDeptFeignClient;
import com.tflow.app.sys.api.feign.external.ExternalPermissionFeignClient;
import com.tflow.app.sys.api.feign.external.ExternalTenantFeignClient;
import com.tflow.app.sys.api.feign.external.ExternalUserFeignClient;
import com.tflow.function.security.resource.client.ResourceServerClients;
import com.tflow.function.security.resource.config.OAuth2ServerEndpoints;
import com.tflow.function.security.resource.resolver.TenantAwareAuthorizationRequestResolver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

/**
 * 外部部署形态下资源服务器的差异配置。
 *
 * <p>外部部署（独立实例、跨网访问授权服务器）和内部部署的鉴权逻辑完全一致，
 * 全部在 {@code tflow-security-resource-server-core} 里。这里只回答三个问题：
 *
 * <ol>
 *   <li><b>调哪个入口</b> —— 走 {@code /external/sys-server/**}，没有服务发现，
 *       地址写死在 {@code External*FeignClient} 的 {@code url} 上；</li>
 *   <li><b>授权服务器地址</b> —— 只有一个公网域名 {@code oauth2.server.domain.login}，
 *       浏览器跳转和服务间调用都用它，没有内网服务名可用；</li>
 *   <li><b>登录到哪个商户</b> —— 本实例固定服务一个商户（{@code oauth2.tenant.code}），
 *       不按 Host 头解析。</li>
 * </ol>
 */
@Configuration
public class ExternalResourceServerConfig {

    /**
     * 本进程的应用名，也是 OAuth client_id
     */
    @Value("${spring.application.name}")
    private String appName;

    /**
     * 本实例固定服务的商户 —— 既用于登录跳转，也用于内部服务间透传
     */
    @Value("${oauth2.tenant.code}")
    private String tenantCode;

    /**
     * 授权服务器的公网域名
     */
    @Value("${oauth2.server.domain.login}")
    private String serverDomain;

    /**
     * 外部调用统一走 {@code /external/**} 入口
     */
    @Bean
    public ResourceServerClients resourceServerClients(ExternalUserFeignClient userFeignClient,
                                                       ExternalPermissionFeignClient permissionFeignClient,
                                                       ExternalTenantFeignClient tenantFeignClient,
                                                       ExternalAuthServerLogoutFeignClient authServerLogoutFeignClient,
                                                       ExternalDataPermFeignClient dataPermFeignClient,
                                                       ExternalDeptFeignClient deptFeignClient) {
        return new ResourceServerClients(
                authServerLogoutFeignClient,
                permissionFeignClient,
                userFeignClient,
                tenantFeignClient,
                dataPermFeignClient,
                deptFeignClient);
    }

    /**
     * 外部部署只有一个域名：浏览器跳转和服务间调用都指向它
     */
    @Bean
    public OAuth2ServerEndpoints oauth2ServerEndpoints() {
        return new OAuth2ServerEndpoints("https://" + serverDomain, "https://" + serverDomain);
    }

    /**
     * 本实例固定服务一个商户，登录不按 Host 头解析
     */
    @Bean
    public TenantAwareAuthorizationRequestResolver tenantAwareAuthorizationRequestResolver(
            ClientRegistrationRepository clientRegistrationRepository) {
        return new TenantAwareAuthorizationRequestResolver(
                clientRegistrationRepository, appName, tenantCode, () -> tenantCode);
    }
}
