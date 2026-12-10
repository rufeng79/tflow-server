package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 更新角色 —— docs/API.md §16.4.4。
 *
 * <p>未传的字段保持原值。
 */
@Data
public class SysmRoleUpdateRequest {

    private String roleName;

    private String roleCode;

    private String remark;
}
