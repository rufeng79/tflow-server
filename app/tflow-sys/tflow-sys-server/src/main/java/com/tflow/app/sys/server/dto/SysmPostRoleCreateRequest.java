package com.tflow.app.sys.server.dto;

import lombok.Data;

import java.util.List;

/**
 * 岗位绑定角色 —— docs/API.md §16.7.2。
 */
@Data
public class SysmPostRoleCreateRequest {

    private Long postId;

    private Long roleId;

    /**
     * 数据权限范围：COMPANY / SUBSIDIARY / TOP_DEPT / DEPT / SELF
     *
     * <p>不传按 {@code SELF}（仅本人）处理，与表默认值一致。
     */
    private String dataScope;

    /**
     * 选填的部门 id —— 填了就在所选范围上再限定到这些部门
     */
    private List<Long> dataScopeDeptIds;
}
