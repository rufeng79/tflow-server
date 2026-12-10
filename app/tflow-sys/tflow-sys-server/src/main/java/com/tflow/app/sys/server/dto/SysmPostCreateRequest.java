package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 创建岗位 —— docs/API.md §16.11.3。
 *
 * <p>岗位挂在部门下，并关联一个职务（职务是字典）。
 */
@Data
public class SysmPostCreateRequest {

    /**
     * 所属部门 id，必填
     */
    private Long deptId;

    /**
     * 关联职务 id，必填
     */
    private Long positionId;

    private String postName;

    private String postCode;

    /**
     * 排序，越小越靠前，缺省 0
     */
    private Integer sort;

    /**
     * 1 启用 / 0 停用，缺省 1
     */
    private Integer status;
}
