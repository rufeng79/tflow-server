package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;

@Data
public class FormResponse {

    private Long id;
    private Long flowId;
    private Long versionId;

    private String formKey;

    private String name;
    private String description;

    private String formSchema;

    private Long createBy;
    private String createByName;
    private Long updateBy;
    private String updateByName;
    private Date createTime;
    private Date updateTime;
}