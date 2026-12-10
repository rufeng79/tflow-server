package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 更新字典项 —— 所属字典不可改（要换字典就删掉重建，避免改完业务数据对不上）
 */
@Data
public class SysmDictItemUpdateRequest {

    private String itemLabel;

    private String itemValue;

    private Integer sort;

    /** 1 启用 / 0 停用 */
    private Integer status;

    private String remark;
}
