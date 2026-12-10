package com.tflow.app.sys.server.response;

import lombok.Data;

/**
 * 批量导入的行级错误 —— docs/API.md §16.1.7 / §16.2.8 / §16.3.10 / §16.5.10。
 *
 * <p>四个模块（部门、职务、用户、菜单）共用同一个结构。
 */
@Data
public class SysmImportFailure {

    /**
     * Excel 文件中的行号（含表头，从 2 起）
     */
    private int row;

    /**
     * 该行的业务编码（部门编码 / 职务编码 / 用户名 / 权限标识）；
     * 该行没有业务编码时为 {@code -}
     */
    private String code;

    /**
     * 错误原因（多个错误以中文分号分隔）
     */
    private String reason;
}
