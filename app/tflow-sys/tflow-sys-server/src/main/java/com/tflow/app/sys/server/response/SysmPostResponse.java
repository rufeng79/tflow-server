package com.tflow.app.sys.server.response;

import lombok.Data;

import java.util.Date;

/**
 * 岗位 —— docs/API.md §16.11.1。
 */
@Data
public class SysmPostResponse {

    private Long id;

    /**
     * 所属部门 id
     */
    private Long deptId;

    /**
     * 所属部门名称（冗余字段，仅展示）
     */
    private String deptName;

    /**
     * 所属部门编码（冗余字段，导出 / 展示用）
     */
    private String deptCode;

    /**
     * 关联职务 id
     */
    private Long positionId;

    /**
     * 关联职务名称（冗余字段，仅展示）
     */
    private String posName;

    /**
     * 关联职务编码（冗余字段，仅展示）
     */
    private String posCode;

    private String postName;

    private String postCode;

    private Integer sort;

    /**
     * 1 启用 / 0 停用
     */
    private Integer status;

    private Date createTime;

    /**
     * 岗位上的在职人数（冗余字段，仅列表展示用）
     */
    private Long userCount;
}
