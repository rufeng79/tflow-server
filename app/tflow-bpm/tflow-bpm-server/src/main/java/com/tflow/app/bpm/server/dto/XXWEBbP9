package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class FormSchemaUpdateRequest {

    /** 表单主键（字符串形态），必须与 URL :id 一致 */
    private String id;

    /** normal / stepped */
    private String type;

    /** normal 模式下的字段列表 */
    private List<Map<String, Object>> fields;

    /** stepped 模式下每个步骤的字段列表 */
    private List<Map<String, Object>> steps;

    /** vertical / horizontal / inline */
    private String layout;

    /** 每行列数 */
    private Integer column;
}