package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 创建字典项。
 */
@Data
public class SysmDictItemCreateRequest {

    /** 所属字典编码 */
    private String dictCode;

    private String itemLabel;

    /** 实际存值，同一字典内唯一 */
    private String itemValue;

    /** 排序，不传按 0 处理 */
    private Integer sort;

    /** 1 启用 / 0 停用，不传按 1 处理 */
    private Integer status;

    private String remark;
}
