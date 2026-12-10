package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 创建角色 —— docs/API.md §16.4.3。
 */
@Data
public class SysmRoleCreateRequest {

    private String roleName;

    private String roleCode;

    private String remark;
}
