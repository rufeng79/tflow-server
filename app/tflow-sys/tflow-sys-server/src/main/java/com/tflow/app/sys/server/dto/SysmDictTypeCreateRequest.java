package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 创建字典类型。
 *
 * <p>{@code dictCode} 建好之后不能改 —— 业务代码按它取选项，改了就取不到了。
 */
@Data
public class SysmDictTypeCreateRequest {

    /** 字典编码，小写字母/数字/下划线，租户内唯一 */
    private String dictCode;

    private String dictName;

    private String remark;

    /** 1 启用 / 0 停用，不传按 1 处理 */
    private Integer status;
}
