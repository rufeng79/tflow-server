package com.tflow.app.sys.server.response;

import lombok.Data;

import java.util.Date;

/**
 * 字典项
 */
@Data
public class SysmDictItemResponse {

    private Long id;

    private String dictCode;

    private String itemLabel;

    private String itemValue;

    private Integer sort;

    /** 1 启用 / 0 停用 */
    private Integer status;

    private String remark;

    private Date createTime;

    private Date updateTime;
}
