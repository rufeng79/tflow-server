package com.tflow.app.sys.server.response;

import lombok.Data;

/**
 * 角色-权限绑定 —— docs/API.md §16.9.1。
 */
@Data
public class SysmRolePermResponse {

    private Long id;

    private Long roleId;

    private Long permId;

    /**
     * 权限标识（冗余字段，仅展示）
     */
    private String permCode;

    /**
     * 权限名称（冗余字段，仅展示）
     */
    private String permName;

    /**
     * menu 菜单 / api 接口 / button 按钮
     */
    private String permType;
}
