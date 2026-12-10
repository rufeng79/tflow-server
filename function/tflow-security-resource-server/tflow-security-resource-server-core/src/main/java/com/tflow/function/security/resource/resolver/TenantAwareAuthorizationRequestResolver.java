package com.tflow.function.security.resource.resolver;

import com.tflow.function.common.context.TenantContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * 跳转授权服务器时带上 tenant_code —— 一个授权服务器服务多个商户，登录到哪个商户
 * 由这次跳转的参数决定。
 *
 * <p><b>tenant_code 从哪来，两种部署不一样：</b>
 * <ul>
 *   <li>内部部署：从 {@link TenantContextHolder} 取本次请求解析出来的商户
 *       （{@code TenantAwareFilter} 按 Host 头写入），取不到就不带参数，
 *       让授权服务器按自己的默认逻辑走；</li>
 *   <li>外部部署：整个实例固定服务一个商户，直接用 {@code oauth2.tenant.code}。</li>
 * </ul>
 * 所以这里不写死来源，由模块注册时传一个 {@code Supplier} 进来。
 */
public class TenantAwareAuthorizationRequestResolver implements OAuth2AuthorizationRequestResolver {

    private final OAuth2AuthorizationRequestResolver delegate;

    /**
     * 内部服务间调用时透传的商户编码（授权服务器据此决定 feign 调用落到哪个商户）
     */
    private final String feignTenantCode;

    /**
     * 本次登录要登录到哪个商户
     */
    private final Supplier<String> tenantCodeSupplier;

    /**
     * 按资源服务器自己解析出来的商户登录
     */
    public TenantAwareAuthorizationRequestResolver(ClientRegistrationRepository clientRegistrationRepository,
                                                   String appName,
                                                   String feignTenantCode) {
        this(clientRegistrationRepository, appName, feignTenantCode, TenantContextHolder::getTenantCode);
    }

    public TenantAwareAuthorizationRequestResolver(ClientRegistrationRepository clientRegistrationRepository,
                                                   String appName,
                                                   String feignTenantCode,
                                                   Supplier<String> tenantCodeSupplier) {
        this.delegate = new DefaultOAuth2AuthorizationRequestResolver(
                clientRegistrationRepository, "/api/" + appName + "/oauth2/authorization"
        );
        this.feignTenantCode = feignTenantCode;
        this.tenantCodeSupplier = Objects.requireNonNull(tenantCodeSupplier, "tenantCodeSupplier");
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        OAuth2AuthorizationRequest req = delegate.resolve(request);
        return appendTenantParam(req);
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String registrationId) {
        OAuth2AuthorizationRequest req = delegate.resolve(request, registrationId);
        return appendTenantParam(req);
    }

    private OAuth2AuthorizationRequest appendTenantParam(OAuth2AuthorizationRequest authReq) {
        if (authReq == null) {
            return null;
        }
        String tenantCode = tenantCodeSupplier.get();
        if (tenantCode == null || tenantCode.isBlank()) {
            return authReq;
        }

        // 追加tenant_code到授权请求参数，最终会拼到authorize的url上
        Map<String, Object> params = new HashMap<>(authReq.getAdditionalParameters());
        params.put("tenant_code", tenantCode);
        params.put("feign_tenant_code", feignTenantCode);

        return OAuth2AuthorizationRequest.from(authReq)
                .additionalParameters(params)
                .build();
    }
}
