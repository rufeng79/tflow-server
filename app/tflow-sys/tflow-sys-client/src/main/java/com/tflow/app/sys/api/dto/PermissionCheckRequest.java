package com.tflow.app.sys.api.dto;

import lombok.Data;

import java.util.List;

/**
 * 权限校验请求 DTO，Feign 接口契约一部分。
 *
 * <p>与 {@code tflow-auth-db} 中 {@code com.tflow.app.sys.server.dto.PermissionCheckRequest}
 * 字段完全一致。复刻一份而非直接复用，避免 {@code tflow-security-resource-server}
 * 通过 {@code tflow-security-authorization-server-api} 反向依赖 {@code tflow-auth-db}
 * （那是 DB 后端模块，资源服务器不该拿到）。
 *
 * <p>{@code authMatchEntity} 取值：{@code ROLE} / {@code AUTHORITY}（与 {@code AuthMatchEntity} 枚举同步）。
 * <br>{@code authMatchType} 取值：{@code ANY} / {@code ALL}（与 {@code AuthMatchType} 枚举同步）。
 */
@Data
public class PermissionCheckRequest {

    private List<String> entities;

    private String authMatchType;

    private String authMatchEntity;
}