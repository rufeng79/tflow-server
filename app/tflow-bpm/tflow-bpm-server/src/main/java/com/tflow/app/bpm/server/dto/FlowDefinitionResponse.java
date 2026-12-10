package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;

@Data
public class FlowDefinitionResponse {

    private Long id;
    private String flowKey;
    private String name;
    private String category;
    private String description;
    private Integer latestVersion;
    private Date lastDeployedAt;
    private Long createBy;
    private String createByName;
    private Long updateBy;
    private String updateByName;
    private Date createTime;
    private Date updateTime;
}