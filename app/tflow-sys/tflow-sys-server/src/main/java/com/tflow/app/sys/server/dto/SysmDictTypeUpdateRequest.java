package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 更新字典类型 —— 编码不可改，只能改名称 / 备注 / 状态
 */
@Data
public class SysmDictTypeUpdateRequest {

    private String dictName;

    private String remark;

    /** 1 启用 / 0 停用 */
    private Integer status;
}
