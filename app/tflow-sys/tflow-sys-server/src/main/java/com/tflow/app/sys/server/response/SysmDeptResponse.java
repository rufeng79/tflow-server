package com.tflow.app.sys.server.response;

import lombok.Data;

import java.util.Date;

/**
 * 部门 —— docs/API.md §16.1.1。
 */
@Data
public class SysmDeptResponse {

    private Long id;

    /**
     * 上级部门 id，0 表示顶级
     */
    private Long parentId;

    private String deptName;

    private String deptCode;

    /**
     * 机构简称
     */
    private String shortName;

    /**
     * 机构类型：company / subsidiary / dept
     */
    private String deptType;

    private String phone;

    private String fax;

    private String address;

    private String remark;

    private Integer sort;

    private Date createTime;
}
