package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 更新岗位 —— docs/API.md §16.11.4。
 *
 * <p>未传的字段保持原值；部门与职务不能清空，传了就必须是存在的 id。
 */
@Data
public class SysmPostUpdateRequest {

    private Long deptId;

    private Long positionId;

    private String postName;

    private String postCode;

    private Integer sort;

    private Integer status;
}
