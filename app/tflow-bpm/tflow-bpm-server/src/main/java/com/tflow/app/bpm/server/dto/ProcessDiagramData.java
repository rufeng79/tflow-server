package com.tflow.app.bpm.server.dto;

import lombok.Data;

/**
 * §13.14 流程图图形数据
 */
@Data
public class ProcessDiagramData {

    /**
     * BPMN 2.0 XML 原文（{@code bpm_flow_version.bpmn_xml}）
     *
     * <p>是实例发起时那个版本的 XML，不是最新版本 —— 老实例重部署后流程图也不会变。
     */
    private String bpmnXml;
}
