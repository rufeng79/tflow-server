package com.tflow.app.auth.server.security.mfa;

import com.tflow.app.auth.server.security.handler.ClientTypeAwareLoginUrlAuthenticationEntryPoint;
import com.tflow.function.common.constant.ClientTypeConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;

import java.io.IOException;

/**
 * 在 {@code /api/auth-server/oauth2/authorize} 端点因 {@code MfaAuthorizationManager}
 * 拒绝（username/password 登录但未完成 TOTP 校验）而触发的
 * {@link AccessDeniedHandler}。
 *
 * <p>行为：直接 302 重定向到 {@code /user/login}，与
 * {@code LoginUrlAuthenticationEntryPoint("/user/login")} 一致 ——
 * 让浏览器重新走登录表单登录流程（Spring Security 会把当前 URL 存进
 * {@code HttpSessionRequestCache}，登录成功后 {@code MfaTotpVerificationController}
 * 通过 {@code requestCache.getRequest(...)} 把它作为 {@code data} 返回）。
 *
 * <p><b>为什么不用 JSON 错误码：</b>前端浏览器走的是 OAuth2 authorize 重定向链，
 * JSON 错误码在 302 重定向时被丢弃；直接走登录页让浏览器自然跳转到表单页，
 * 后续由 {@code LoginAuthenticationSuccessHandler} 在登录成功后判定 TOTP 绑定
 * 状态并返回 JSON 错误码，前端据此弹 TOTP 输入框或引导用户去绑定。
 */
public class MfaAccessDeniedHandler implements AccessDeniedHandler {

    private final RequestCache requestCache = new HttpSessionRequestCache();

    @Override
    public void handle(HttpServletRequest request,
                       HttpServletResponse response,
                       AccessDeniedException ex) throws IOException {
        // sendRedirect 默认发 302 + Location header；
        // 浏览器 GET /user/login → formLogin → LoginAuthenticationSuccessHandler
        // （session 已存 SavedRequest = 当前 /api/auth-server/oauth2/authorize URL）
        requestCache.saveRequest(request, response);

        String clientType = request.getHeader(ClientTypeConstants.HEADER_NAME);
        response.sendRedirect(ClientTypeConstants.MOBILE.equalsIgnoreCase(clientType) ? ClientTypeAwareLoginUrlAuthenticationEntryPoint.MOBILE_LOGIN_URL : ClientTypeAwareLoginUrlAuthenticationEntryPoint.DEFAULT_LOGIN_URL);
    }
}