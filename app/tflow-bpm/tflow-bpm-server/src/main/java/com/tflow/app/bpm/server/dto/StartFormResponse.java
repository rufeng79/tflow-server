package com.tflow.app.bpm.server.dto;

import lombok.Data;

/**
 * §13.2 流程启动表单响应
 */
@Data
public class StartFormResponse {

    private Long flowDefinitionId;
    private Long flowVersionId;
    private Long formId;
    private String formName;
    private String flowName;
    private String category;
    private String versionName;
    private String formSchema;
}