package com.tflow.app.sys.api.dto;

import org.jspecify.annotations.Nullable;

/**
 * 用户概要信息（BPM 微服务对外依赖的最小用户视图）。
 *
 * <p>由 {@code tflow-auth-db} 的 {@code SysUserInternalController} 返回，
 * 也由 {@code tflow-bpm} 的 BPM 服务通过 Feign 客户端消费。
 */
public record UserSummary(
        Long id,
        String username,
        @Nullable String displayName,
        @Nullable String email
) {
}