package com.tflow.function.security.resource.filter;

import com.tflow.app.sys.api.dto.PermissionBatchCheckRequest;
import com.tflow.app.sys.api.feign.PermissionFeignClient;
import com.tflow.function.common.security.entity.AuthUser;
import com.tflow.function.common.struct.Result;
import com.tflow.function.common.utils.ResponseUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 批量权限校验端点 —— docs/API.md §6.9。 给前端用的
 *
 * <p><b>路径：</b>{@code POST /api/permissions/check}。<br>
 * <b>请求：</b>{@code { "codes": ["user:menu:view", ...] }}（≤ 100 条）。<br>
 * <b>响应：</b>{@code { success: true, data: { "user:menu:view": true, ... } }}，
 * key 集合与请求 codes 完全一致；SUPER_ADMIN 用户所有码返回 {@code true}；
 * 未知码默认 {@code false}。
 *
 * <p><b>为什么是 Filter 而不是 Controller：</b>
 * 这条端点的语义是「会话上下文相关的读操作」，不依赖任何业务 service，
 * 也无需走 {@code @PreAuthorize}（每个码都要单独断一次，等于 N 次 RPC）；
 * 直接在 Filter 里做「读 body → 调一次内部 Feign → 写 JSON」三步走最快。
 *
 * <p><b>与 {@link com.tflow.security.resource.server.authorize.ApiAuthorizationManager}
 * 内部端点配合：</b>Filter 负责「批量给前端用」的高频按键查询；{@code ApiAuthorizationManager}
 * 负责「方法级 {@code @PreAuthorize}」的单点判定。两者共用
 * {@link SysUserPermissionCheckFeignClient} 但走不同的 RPC 端点（前者
 * {@code /permissions/check-batch}，后者 {@code /permission/check}），
 * 因为契约不同：批量端返回 {@code Map<String, Boolean>}，单点端返回 {@code Boolean}。
 *
 * <p><b>未登录：</b>直接返回 401，不进入 Feign 调用 —— 避免把无效请求打到下游。
 */
@Slf4j
public class PermissionCheckFilter extends OncePerRequestFilter {

    private final JsonMapper jsonMapper;
    private final PermissionFeignClient permissionFeignClient;
    /**
     * 资源服务器所属 client 的 OAuth client_id 字符串 —— 本进程的
     * {@code spring.application.name}（如 {@code "auth-server"}）。
     * sys-server 据此把权限码查询限定到本 client 范围
     * （新表 {@code permission} 按 client 严格隔离）。
     */
    private final String clientName;

    private final RequestMatcher requestMatcher;

    private final Supplier<SecurityContextHolderStrategy> securityContextHolderStrategy =
            SecurityContextHolder::getContextHolderStrategy;

    public PermissionCheckFilter(String appName, JsonMapper jsonMapper, PermissionFeignClient permissionFeignClient, String clientName) {
        this.requestMatcher = PathPatternRequestMatcher.withDefaults()
                .matcher(HttpMethod.POST, "/api/" + appName + "/permissions/check");
        this.jsonMapper = jsonMapper;
        this.permissionFeignClient = permissionFeignClient;
        this.clientName = clientName;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!requestMatcher.matches(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        Authentication authentication = currentAuthentication();

        // 未登录：直接 401；不走 Feign，避免给 auth-db 端带来无谓请求。
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AuthUser principal)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        Long userId = principal.getUserId();
        if (userId == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        PermissionBatchCheckRequest batchRequest;
        try {
            // request body 是一次性的：Filter 短路掉下游链，所以可以放心读完整个 body。
            batchRequest = jsonMapper.readValue(request.getInputStream(), PermissionBatchCheckRequest.class);
        } catch (IOException e) {
            log.warn("读取 /api/permissions/check 请求体失败: {}", e.getMessage());
            ResponseUtils.writeJson(response, jsonMapper,
                    Result.error("400", "请求体不是合法 JSON"));
            return;
        }

        Result<Map<String, Boolean>> result;
        try {
            result = permissionFeignClient.checkPermissions(userId, clientName, batchRequest);
        } catch (Exception e) {
            log.warn("批量权限校验 Feign 调用失败: {}", e.getMessage());
            ResponseUtils.writeJson(response, jsonMapper,
                    Result.error("500", "权限校验服务暂不可用"));
            return;
        }

        ResponseUtils.writeJson(response, jsonMapper, result);
    }

    private Authentication currentAuthentication() {
        Authentication authentication = securityContextHolderStrategy.get().getContext().getAuthentication();
        if (authentication == null) {
            return null;
        }
        return authentication;
    }
}