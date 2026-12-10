package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;

@Data
public class FlowVersionResponse {

    private Long id;
    private Long definitionId;
    private Integer version;
    private String description;

    /**
     * 初始表单 id —— 该版本下 bpm_form 的 id，发起该版本的流程时用它；没有为 null
     */
    private Long initialFormId;

    private Integer status;
    private String bpmnXml;
    private String flowableDeploymentId;
    private String flowableProcessDefId;
    private Date deployedAt;
    private Date suspendedAt;
    private Long createBy;
    private String createByName;
    private Long updateBy;
    private String updateByName;
    private Date createTime;
    private Date updateTime;
}