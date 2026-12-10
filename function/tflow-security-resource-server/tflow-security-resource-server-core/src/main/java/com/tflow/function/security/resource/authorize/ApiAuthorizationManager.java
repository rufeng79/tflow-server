package com.tflow.function.security.resource.authorize;

import com.tflow.app.sys.api.dto.PermissionCheckRequest;
import com.tflow.app.sys.api.feign.PermissionFeignClient;
import com.tflow.function.common.security.entity.AuthUser;
import com.tflow.function.common.struct.Result;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.function.Supplier;

@RequiredArgsConstructor
public class ApiAuthorizationManager<T extends @Nullable Object> implements AuthorizationManager<T> {

    private final AuthMatchEntity authMatchEntity;
    private final AuthMatchType authMatchType;
    private final List<String> entities;
    private final PermissionFeignClient permissionFeignClient;
    /**
     * 当前资源服务器所属 client 的 OAuth client_id 字符串 ——
     * 就是本进程的 {@code spring.application.name}（如 {@code "auth-server"}）。
     *
     * <p>用于把 {@code hasAuthority(...)} 里的 code 限定到该 client 范围：
     * 新表 {@code permission} 按 client 严格隔离（唯一键
     * {@code (client_id, perm_code)}），sys-server 收到应用名之后先查
     * {@code sys_oauth_client} 拿到 client 主键，再按主键过滤权限。
     */
    private final String clientName;

    @Override
    public @Nullable AuthorizationResult authorize(Supplier<? extends @Nullable Authentication> authentication, T object) {
        Authentication auth = authentication.get();
        if (auth == null) {
            return new AuthorizationDecision(false);
        }

        AuthUser principal = (AuthUser) auth.getPrincipal();
        Long userId = principal.getUserId();

        if (userId == null) {
            return new AuthorizationDecision(false);
        }

        boolean authorized = checkPermission(userId);

        return new AuthorizationDecision(authorized);
    }

    private boolean checkPermission(Long userId) {
        PermissionCheckRequest request = new PermissionCheckRequest();
        request.setEntities(entities);
        request.setAuthMatchEntity(authMatchEntity.name());
        request.setAuthMatchType(authMatchType.name());

        try {
            Result<Boolean> response = permissionFeignClient.checkPermission(userId, clientName, request);
            return response != null && response.isSuccess() && Boolean.TRUE.equals(response.getData());
        } catch (Exception e) {
            return false;
        }
    }
}