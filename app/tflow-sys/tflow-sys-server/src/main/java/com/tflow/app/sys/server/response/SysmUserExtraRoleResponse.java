package com.tflow.app.sys.server.response;

import lombok.Data;

import java.util.Date;
import java.util.List;

/**
 * 用户-额外角色绑定 —— docs/API.md §16.8.1。
 */
@Data
public class SysmUserExtraRoleResponse {

    private Long id;

    private Long userId;

    /**
     * 授权岗位；历史数据为 {@code null}，表示不限岗位
     */
    private Long postId;

    /**
     * 授权岗位名称（冗余字段，仅展示）
     */
    private String postName;

    private Long roleId;

    /**
     * 覆盖同角色在 {@code post_role} 上的数据范围；{@code null} 表示不覆盖
     */
    private String dataScope;

    /**
     * 选填的部门 id，空列表表示不限部门
     */
    private List<Long> dataScopeDeptIds;

    /**
     * 过期时间，null 表示永久有效
     */
    private Date expireAt;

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
