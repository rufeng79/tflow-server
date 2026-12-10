package com.tflow.app.bpm.server.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.IService;
import com.tflow.app.bpm.server.dto.FlowDefinitionCreateRequest;
import com.tflow.app.bpm.server.dto.FlowDefinitionResponse;
import com.tflow.app.bpm.server.dto.FlowDefinitionUpdateRequest;
import com.tflow.app.bpm.server.entity.FlowDefinition;

public interface FlowDefinitionService extends IService<FlowDefinition> {

    Page<FlowDefinition> listDefinitions(String name, String flowKey, String category, long page, long size);

    FlowDefinition getDefinition(Long id);

    FlowDefinitionResponse createDefinition(FlowDefinitionCreateRequest request);

    FlowDefinitionResponse updateDefinition(Long id, FlowDefinitionUpdateRequest request);

    FlowDefinition deleteDefinition(Long id);
}