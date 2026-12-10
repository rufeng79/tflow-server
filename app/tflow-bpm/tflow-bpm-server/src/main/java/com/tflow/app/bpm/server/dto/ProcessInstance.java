package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;

/**
 * §13.3 流程实例响应
 */
@Data
public class ProcessInstance {

    private String id;
    private Long flowDefinitionId;
    private Long flowVersionId;
    private Long startBy;
    private String startByName;
    private Date startTime;
    private String status;
    private String currentTaskName;
}