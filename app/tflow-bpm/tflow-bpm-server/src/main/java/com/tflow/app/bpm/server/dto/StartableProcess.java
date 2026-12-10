package com.tflow.app.bpm.server.dto;

import lombok.Data;

/**
 * §13.1 可发起流程列表项
 */
@Data
public class StartableProcess {

    private Long id;
    private String flowKey;
    private String name;
    private String category;
    private String description;
    private Long deployedVersionId;
    private String deployedVersionName;
}