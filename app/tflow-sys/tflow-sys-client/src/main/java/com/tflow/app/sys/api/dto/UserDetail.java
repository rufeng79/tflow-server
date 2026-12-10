package com.tflow.app.sys.api.dto;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * 用户详情（资源服务器侧 {@code IUserService} 的内部传输对象）。
 *
 * <p>由 {@code tflow-auth-db} 的 {@code SysUserInternalController} 暴露，
 * 经由 {@link com.tflow.app.sys.server.client.feign.AuthDbUserServiceFeignClient}
 * 被 {@code tflow-security-resource-server} 的 {@code FeignUserService} 消费，
 * 最终被转换为 {@code AuthUser} / {@code UserInfo}。
 *
 * <p>字段同时满足 {@code AuthUser}（userId/username/password/authorities）
 * 与 {@code UserInfo}（id/username/password/email/phone/status）的构造需求。
 */
public record UserDetail(
        Long id,
        String username,
        @Nullable String password,
        @Nullable String email,
        @Nullable String phone,
        @Nullable Integer status,
        @Nullable List<String> authorities
) {
}
