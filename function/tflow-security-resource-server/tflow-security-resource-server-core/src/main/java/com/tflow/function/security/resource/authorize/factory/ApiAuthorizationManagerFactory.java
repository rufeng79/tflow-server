package com.tflow.function.security.resource.authorize.factory;


import com.tflow.app.sys.api.feign.PermissionFeignClient;
import com.tflow.function.security.resource.authorize.ApiAuthorizationManager;
import com.tflow.function.security.resource.authorize.AuthMatchEntity;
import com.tflow.function.security.resource.authorize.AuthMatchType;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagerFactory;
import org.springframework.security.authorization.AuthorizationManagers;

import java.util.List;

@RequiredArgsConstructor
public class ApiAuthorizationManagerFactory<T extends @Nullable Object> implements AuthorizationManagerFactory<T> {

    /**
     * 当前资源服务器的应用名（{@code spring.application.name}），
     * 同时也是本进程的 OAuth client_id 字符串 —— 传给 sys-server 后由它
     * 翻译成 {@code sys_oauth_client.id}，用来把新表 {@code permission}
     * 的查询限定到本 client 范围（唯一键 {@code (client_id, perm_code)}）。
     */
    private final String appName;
    private final PermissionFeignClient permissionFeignClient;

    @Override
    public AuthorizationManager<T> hasAuthority(String authority) {
        return new ApiAuthorizationManager<>(AuthMatchEntity.AUTHORITY, AuthMatchType.ALL, List.of(authority), permissionFeignClient, appName);
    }

    @Override
    public AuthorizationManager<T> hasAllAuthorities(String... authorities) {
        return new ApiAuthorizationManager<>(AuthMatchEntity.AUTHORITY, AuthMatchType.ALL, List.of(authorities), permissionFeignClient, appName);
    }

    @Override
    public AuthorizationManager<T> hasAnyAuthority(String... authorities) {
        return new ApiAuthorizationManager<>(AuthMatchEntity.AUTHORITY, AuthMatchType.ANY, List.of(authorities), permissionFeignClient, appName);
    }

    @Override
    public AuthorizationManager<T> hasRole(String role) {
        return new ApiAuthorizationManager<>(AuthMatchEntity.ROLE, AuthMatchType.ALL, List.of(role), permissionFeignClient, appName);
    }

    @Override
    public AuthorizationManager<T> hasAllRoles(String... roles) {
        return new ApiAuthorizationManager<>(AuthMatchEntity.ROLE, AuthMatchType.ALL, List.of(roles), permissionFeignClient, appName);
    }

    @Override
    public AuthorizationManager<T> hasAnyRole(String... roles) {
        return new ApiAuthorizationManager<>(AuthMatchEntity.ROLE, AuthMatchType.ANY, List.of(roles), permissionFeignClient, appName);
    }

    @Override
    public AuthorizationManager<T> permitAll() {
        return AuthorizationManagerFactory.super.permitAll();
    }

    @Override
    public AuthorizationManager<T> authenticated() {
        AuthorizationManager<T> authenticatedManager = AuthorizationManagerFactory.super.authenticated();
//        AuthorizationManager<T> authorityAuthorizationManager = hasAuthority(appName + ":operation");
        return AuthorizationManagers.allOf(new AuthorizationDecision(false), authenticatedManager);
    }
}