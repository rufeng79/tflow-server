package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 分配权限给角色 —— docs/API.md §16.9.2。
 */
@Data
public class SysmRolePermCreateRequest {

    private Long roleId;

    private Long permId;
}
