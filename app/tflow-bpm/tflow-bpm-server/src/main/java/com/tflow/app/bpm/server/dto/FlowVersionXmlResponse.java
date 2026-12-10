package com.tflow.app.bpm.server.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class FlowVersionXmlResponse {
    private String bpmnXml;
    private Integer version;
}