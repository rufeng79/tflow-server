package com.tflow.app.bpm.server.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class FlowVersionXmlUpdateRequest {

    @NotBlank(message = "{validation.bpmnxml.notblank}")
    private String bpmnXml;
}