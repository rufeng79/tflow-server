package com.tflow.app.auth.server.security.handler;

import com.tflow.function.common.constant.ClientTypeConstants;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;

import java.io.IOException;

/**
 * 按客户端类型选择登录页的 {@link AuthenticationEntryPoint}。
 *
 * <p>网关会把 User-Agent 判定结果写入 {@code X-Client-Type}：
 * <ul>
 *     <li>{@code mobile} → 跳转 {@code /login}（移动端登录页）</li>
 *     <li>其它情况 → 保持原有行为，跳转 {@code /auth-server/user/login}</li>
 * </ul>
 */
public class ClientTypeAwareLoginUrlAuthenticationEntryPoint implements AuthenticationEntryPoint {

    public static final String MOBILE_LOGIN_URL = "/auth-server/h5/user/login";
    public static final String DEFAULT_LOGIN_URL = "/auth-server/user/login";

    private final AuthenticationEntryPoint mobileEntryPoint = new LoginUrlAuthenticationEntryPoint(MOBILE_LOGIN_URL);
    private final AuthenticationEntryPoint defaultEntryPoint = new LoginUrlAuthenticationEntryPoint(DEFAULT_LOGIN_URL);

    @Override
    public void commence(HttpServletRequest request,
                         HttpServletResponse response,
                         AuthenticationException authException) throws IOException, ServletException {
        delegate(request).commence(request, response, authException);
    }

    private AuthenticationEntryPoint delegate(HttpServletRequest request) {
        String clientType = request.getHeader(ClientTypeConstants.HEADER_NAME);
        return ClientTypeConstants.MOBILE.equalsIgnoreCase(clientType) ? mobileEntryPoint : defaultEntryPoint;
    }
}
