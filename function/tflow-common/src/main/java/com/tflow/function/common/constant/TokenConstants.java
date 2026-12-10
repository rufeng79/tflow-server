package com.tflow.function.common.constant;

public class TokenConstants {
    public static final String REFRESH_TOKEN_ATTR_NAME = "refreshToken";
    public static final String REFRESH_TOKEN_HEADER_NAME = "X-RefreshToken";

    /**
     * 用户上下文 HTTP header 名 —— 由上游 Feign 调用的
     * {@code tflow-open-feign.FeignConfig.requestInterceptor} 写入
     * （{@code authorization_code} / {@code refresh_token} 链路下用户身份的传递信号）。
     *
     * <p><b>值必须与 {@code com.tflow.openfeign.config.Constants.FEIGN_USER_CONTEXT_HEADER}
     * 字符串一致</b>（写 header 和读 header 跨越 client / server 边界，两边各自维护常量，
     * 但字面值契约不变 —— 修改任何一处都需同步另一边）。
     *
     * <p><b>内容：</b>{@code user_id}（{@link Long}，{@code JwtConfiguration#tokenCustomizer}
     * 在用户 JWT 签发时写入），不是 JWT token value。
     *
     * <p><b>读取方：</b>{@code tflow-security-resource-server.filter.ServiceAuthenticationFilter}
     * 从该 header 取 userId，构造 {@code UsernamePasswordAuthenticationToken(AuthUser(userId), null, [ROLE_USER])}
     * 写入 {@link org.springframework.security.core.context.SecurityContextHolder}，
     * 让下游业务代码可通过 {@link com.tflow.security.common.utils.UserUtils#currentUserId()}
     * 取 userId，{@code CommonMetaObjectHandler} 自动填 MyBatis createBy/updateBy。
     */
    public static final String USER_CONTEXT_HEADER_NAME = "X-User-Context";
    public static final String TENANT_ID_HEADER_NAME = "X-Tenant-Context";
    public static final String FEIGN_TENANT_CODE_HEADER_NAME = "X-Feign-Tenant-Context";
    public static final String TENANT_CODE_HEADER_NAME = "X-Tenant-Code";
}