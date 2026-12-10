package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 创建职务 —— docs/API.md §16.2.3。
 *
 * <p>职务是扁平字典：没有上级，也不挂部门。
 */
@Data
public class SysmPositionCreateRequest {

    private String posName;

    private String posCode;

    /**
     * 职务等级 —— 数字越小等级越高；不传按 100 处理
     */
    private Integer posLevel;

    /**
     * 职务等级名称 —— 同一等级共用；不传为空
     */
    private String posLevelName;

    private String description;
}
