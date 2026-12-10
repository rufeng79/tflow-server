package com.tflow.app.bpm.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class FlowDefinitionCreateRequest {

    @NotBlank(message = "{validation.flowkey.notblank}")
    @Size(max = 50, message = "{validation.flowkey.size}")
    @Pattern(regexp = "^[a-z0-9._-]+$", message = "{validation.flowkey.pattern}")
    private String flowKey;

    @NotBlank(message = "{validation.flowname.notblank}")
    @Size(max = 100, message = "{validation.flowname.size}")
    private String name;

    @NotBlank(message = "{validation.flowcategory.notblank}")
    private String category;

    private String description;
}