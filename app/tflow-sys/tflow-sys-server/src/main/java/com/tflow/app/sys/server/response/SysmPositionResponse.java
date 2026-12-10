package com.tflow.app.sys.server.response;

import lombok.Data;

import java.util.Date;

/**
 * 职务 —— docs/API.md §16.2.1。
 */
@Data
public class SysmPositionResponse {

    private Long id;

    private String posName;

    private String posCode;

    /**
     * 职务等级 —— 数字越小等级越高
     */
    private Integer posLevel;

    /**
     * 职务等级名称 —— 同一等级共用
     */
    private String posLevelName;

    private String description;

    private Date createTime;
}
