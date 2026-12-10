package com.tflow.app.sys.api.dto;

import lombok.Data;

import java.util.List;

/**
 * 批量权限校验请求 —— 与 docs/API.md §6.9 对齐。
 *
 * <p>与 {@link PermissionCheckRequest} 不同：{@code §6.9} 的契约是「传一组码，回一组布尔值」，
 * 不需要调用方区分 ROLE / AUTHORITY、不需要 ALL / ANY。服务端会同时按角色编码和权限编码
 * 两路查表，任一命中即视为该码被用户拥有。
 *
 * <p>未知码默认返回 {@code false}（不抛错、不增删 key）。
 */
@Data
public class PermissionBatchCheckRequest {

    private List<String> codes;
}