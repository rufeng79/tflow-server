package com.tflow.app.sys.server.response;

import lombok.Data;

import java.util.Date;

/**
 * 字典类型
 */
@Data
public class SysmDictTypeResponse {

    private Long id;

    private String dictCode;

    private String dictName;

    private String remark;

    /** 1 启用 / 0 停用 */
    private Integer status;

    /** 字典项数量 —— 列表里直接显示，省得逐行再查一次 */
    private Long itemCount;

    private Date createTime;

    private Date updateTime;
}
