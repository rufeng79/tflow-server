package com.tflow.app.bpm.server.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class FlowDefinitionUpdateRequest {

    @Size(max = 100, message = "{validation.flowname.size}")
    private String name;

    private String category;

    private String description;
}