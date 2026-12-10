package com.tflow.app.sys.server.response;

import lombok.Data;

import java.util.List;

/**
 * 岗位-角色绑定 —— docs/API.md §16.7.1。
 */
@Data
public class SysmPostRoleResponse {

    private Long id;

    private Long postId;

    private Long roleId;

    /**
     * 数据权限范围，见 {@code DataScopeType}
     */
    private String dataScope;

    /**
     * 选填的部门 id，空列表表示不限部门
     */
    private List<Long> dataScopeDeptIds;

    /**
     * 角色名称（冗余字段，仅展示）
     */
    private String roleName;

    /**
     * 角色编码（冗余字段，仅展示）
     */
    private String roleCode;

    /**
     * 角色备注（冗余字段，仅展示）
     */
    private String remark;
}
