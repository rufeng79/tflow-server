package com.tflow.app.sys.server.response;

import lombok.Data;

import java.util.Date;

/**
 * 用户原始字段 —— docs/API.md §16.3.2 {@code GET /api/sys-server/users/all}。
 *
 * <p>全量接口只返回原始字段，不带列表接口里的冗余展示字段
 * （{@code deptName} / {@code leaderName} / {@code positionNames} 等）。
 */
@Data
public class SysmUserSimpleResponse {

    private Long id;

    private String username;

    /**
     * 姓名
     */
    private String displayName;

    private String email;

    /**
     * 所属部门 id —— 取当前登录岗位的部门，只读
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
}
