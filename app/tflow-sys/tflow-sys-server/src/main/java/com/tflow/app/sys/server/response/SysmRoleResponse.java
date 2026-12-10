package com.tflow.app.sys.server.response;

import lombok.Data;

/**
 * 角色 —— docs/API.md §16.4.1。
 */
@Data
public class SysmRoleResponse {

    private Long id;

    private String roleName;

    private String roleCode;

    private String remark;

    /**
     * 已分配权限数（冗余字段，仅展示）
     */
    private Integer permCount;
}
