package com.tflow.function.security.resourceserver.converter;

import com.tflow.function.common.security.authentication.ExternalAuthentication;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.util.StringUtils;

/**
 * 把验签后的服务 JWT 转成 {@link ServiceAuthentication}。
 *
 * <p><b>校验规则：</b>
 * <ol>
 *   <li>必须有 {@code client_only=true} claim —— auth-server 的
 *       {@code JwtConfiguration#tokenCustomizer} 在 {@code client_credentials}
 *       路径上盖的戳（用户 JWT 不带这个 claim）</li>
 *   <li>不能有 {@code user_id} claim —— 用户 JWT 的标志，
 *       {@code /internal/**} 必须拒绝</li>
 *   <li>{@code cid} claim 缺失则回退到 {@code sub}（client_credentials 的 sub 即 clientId）</li>
 *   <li>不通过抛 {@link OAuth2AuthenticationException}，
 *       Spring Security 默认转为 HTTP 401（{@code BearerTokenAuthenticationEntryPoint}）</li>
 * </ol>
 *
 * <p><b>替代旧的 {@code ServiceJwtAuthenticationConverter}：</b>行为等价（同样的 claim 校验），
 * 但返回的 Authentication 类型从 {@code UsernamePasswordAuthenticationToken}
 * 变为 {@link ServiceAuthentication}。{@link ServiceAuthentication#ROLE_SERVICE}
 * 字符串不变，下游 {@link com.tflow.security.common.utils.UserUtils#currentServiceName()}
 * 识别规则无需修改。
 *
 * <p>挂到 {@code JwtAuthenticationProvider} 上：
 * <pre>
 *     JwtAuthenticationProvider provider = new JwtAuthenticationProvider(jwtDecoder);
 *     provider.setJwtAuthenticationConverter(new ServiceAuthenticationConverter());
 * </pre>
 */
public class ExternalServiceAuthenticationConverter implements Converter<Jwt, ExternalAuthentication> {

    /**
     * OAuth2 error code —— Spring Security 资源服务器在响应体里
     * 通过 {@code error} 字段返回，便于客户端区分错误类型。
     */
    private static final String ERROR_CODE = "service_token_invalid";

    @Override
    public ExternalAuthentication convert(Jwt jwt) {
        Object clientOnly = jwt.getClaim("client_only");
        if (!Boolean.TRUE.equals(clientOnly)) {
            throw new OAuth2AuthenticationException(new OAuth2Error(
                    ERROR_CODE,
                    "Token is not a service token (missing client_only=true)",
                    null));
        }
        if (jwt.getClaim("user_id") != null) {
            throw new OAuth2AuthenticationException(new OAuth2Error(
                    ERROR_CODE,
                    "User JWT not allowed on /internal/** endpoints",
                    null));
        }

        String clientId = jwt.getClaimAsString("cid");
        if (!StringUtils.hasText(clientId)) {
            throw new OAuth2AuthenticationException(new OAuth2Error(
                    ERROR_CODE,
                    "Token is not a service token (missing cid)",
                    null));
        }

        String tenantId = jwt.getClaimAsString("tenant_id");
        if (!StringUtils.hasText(tenantId)) {
            throw new OAuth2AuthenticationException(new OAuth2Error(
                    ERROR_CODE,
                    "Token is not a service token (missing tenant_id)",
                    null));
        }

        return new ExternalAuthentication(null, clientId, Long.valueOf(tenantId));
    }
}