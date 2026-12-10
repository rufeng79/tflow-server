package com.tflow.app.sys.server.response;

import lombok.Data;

import java.util.Date;
import java.util.List;

/**
 * 用户 —— docs/API.md §16.3.1。
 */
@Data
public class SysmUserResponse {

    private Long id;

    private String username;

    /**
     * 姓名
     */
    private String displayName;

    private String email;

    /**
     * 所属部门 id —— 取当前登录岗位的部门，只读
     *
     * <p>部门不再是用户的属性：要改请改岗位分配；用户自己换部门是切换岗位。
     */
    private Long deptId;

    /**
     * 行政直接上级的用户 id
     */
    private Long leaderId;

    /**
     * 1 启用 / 0 禁用
     */
    private Integer status;

    private Date createTime;

    /**
     * 所属部门名称（冗余字段，仅展示）
     */
    private String deptName;

    /**
     * 直属上级姓名（冗余字段，仅展示）
     */
    private String leaderName;

    /**
     * 在职岗位 id 列表（冗余字段，仅展示）
     */
    private List<Long> postIds;

    /**
     * 在职岗位名称，顿号分隔（冗余字段，仅展示）
     */
    private String postNames;

    /**
     * 额外角色名称，顿号分隔（冗余字段，仅展示）
     */
    private String extraRoleNames;
}
