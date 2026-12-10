package com.tflow.app.sys.server.dto;

import lombok.Data;

import java.util.Date;
import java.util.List;

/**
 * 分配额外角色给用户 —— docs/API.md §16.8.2。
 */
@Data
public class SysmUserExtraRoleCreateRequest {

    private Long userId;

    /**
     * 授权岗位，必填 —— 额外角色是「在某个岗位上」多给的
     */
    private Long postId;

    private Long roleId;

    /**
     * 覆盖同角色在 {@code post_role} 上的数据范围
     *
     * <p>不传 / {@code null} 表示不覆盖，沿用岗位配置。
     */
    private String dataScope;

    /**
     * 选填的部门 id；不覆盖时忽略
     */
    private List<Long> dataScopeDeptIds;

    /**
     * 过期时间，null 表示永久
     */
    private Date expireAt;
}
