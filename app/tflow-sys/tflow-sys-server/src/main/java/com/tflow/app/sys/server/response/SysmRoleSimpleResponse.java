package com.tflow.app.sys.server.response;

import lombok.Data;

/**
 * 角色原始字段 —— docs/API.md §16.4.2 {@code GET /api/sys-server/roles/all}。
 *
 * <p>全量接口不返回列表接口里的 {@code permCount}。
 */
@Data
public class SysmRoleSimpleResponse {

    private Long id;

    private String roleName;

    private String roleCode;

    private String remark;
}
