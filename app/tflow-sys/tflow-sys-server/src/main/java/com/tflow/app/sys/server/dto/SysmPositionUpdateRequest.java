package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 更新职务 —— docs/API.md §16.2.4。
 *
 * <p>未传的字段保持原值。
 */
@Data
public class SysmPositionUpdateRequest {

    private String posName;

    private String posCode;

    /**
     * 职务等级 —— 数字越小等级越高；不传保持原值
     */
    private Integer posLevel;

    /**
     * 职务等级名称 —— 不传保持原值
     */
    private String posLevelName;

    private String description;
}
