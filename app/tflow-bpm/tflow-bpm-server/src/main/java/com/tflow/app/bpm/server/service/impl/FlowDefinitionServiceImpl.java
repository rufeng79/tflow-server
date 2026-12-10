package com.tflow.app.bpm.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.bpm.server.dto.FlowDefinitionCreateRequest;
import com.tflow.app.bpm.server.dto.FlowDefinitionResponse;
import com.tflow.app.bpm.server.dto.FlowDefinitionUpdateRequest;
import com.tflow.app.bpm.server.entity.FlowDefinition;
import com.tflow.app.bpm.server.entity.FlowVersion;
import com.tflow.app.bpm.server.mapper.normal.FlowDefinitionMapper;
import com.tflow.app.bpm.server.mapper.normal.FlowVersionMapper;
import com.tflow.app.bpm.server.service.FlowDefinitionService;
import com.tflow.web.exception.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FlowDefinitionServiceImpl
        extends ServiceImpl<FlowDefinitionMapper, FlowDefinition>
        implements FlowDefinitionService {

    private final FlowVersionMapper versionMapper;

    private static final String EMPTY_BPMN = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<bpmn:definitions xmlns:bpmn=\"http://www.omg.org/spec/BPMN/20100524/MODEL\"\n" +
            "  xmlns:bpmndi=\"http://www.omg.org/spec/BPMN/20100524/DI\"\n" +
            "  xmlns:dc=\"http://www.omg.org/spec/DD/20100524/DC\"\n" +
            "  xmlns:di=\"http://www.omg.org/spec/DD/20100524/DI\"\n" +
            "  id=\"Definitions_1\"\n" +
            "  targetNamespace=\"http://bpmn.io/schema/bpmn\">\n" +
            "\n" +
            "  <bpmn:process id=\"Process_1\" name=\"Business Process\" isExecutable=\"true\"/>\n" +
            "\n" +
            "  <bpmndi:BPMNDiagram id=\"BPMNDiagram_1\">\n" +
            "    <bpmndi:BPMNPlane id=\"BPMNPlane_1\" bpmnElement=\"Process_1\"/>\n" +
            "  </bpmndi:BPMNDiagram>\n" +
            "\n" +
            "</bpmn:definitions>";

    @Override
    public Page<FlowDefinition> listDefinitions(String name, String flowKey, String category, long page, long size) {
        Page<FlowDefinition> p = new Page<>(page, size);
        LambdaQueryWrapper<FlowDefinition> wrapper = new LambdaQueryWrapper<>();
        if (name != null && !name.isEmpty()) {
            wrapper.like(FlowDefinition::getName, name);
        }
        if (flowKey != null && !flowKey.isEmpty()) {
            wrapper.like(FlowDefinition::getFlowKey, flowKey);
        }
        if (category != null && !category.isEmpty()) {
            wrapper.eq(FlowDefinition::getCategory, category);
        }
        wrapper.orderByDesc(FlowDefinition::getCreateTime);
        return baseMapper.selectPage(p, wrapper);
    }

    @Override
    public FlowDefinition getDefinition(Long id) {
        FlowDefinition def = baseMapper.selectById(id);
        if (def == null) {
            throw new BizException("validation.flow.notfound");
        }
        return def;
    }

    @Override
    @Transactional
    public FlowDefinitionResponse createDefinition(FlowDefinitionCreateRequest request) {
        LambdaQueryWrapper<FlowDefinition> codeCheck = new LambdaQueryWrapper<>();
        codeCheck.eq(FlowDefinition::getFlowKey, request.getFlowKey());
        if (baseMapper.selectCount(codeCheck) > 0) {
            throw new BizException("validation.flowkey.exists");
        }

        FlowDefinition def = new FlowDefinition();
        def.setFlowKey(request.getFlowKey());
        def.setName(request.getName());
        def.setCategory(request.getCategory());
        def.setDescription(request.getDescription());
        // 刚创建时只有 v1 草稿，没有任何生效版本，latestVersion 保持 null
        baseMapper.insert(def);

        // 初始化 v1 草稿版本
        FlowVersion v1 = new FlowVersion();
        v1.setDefinitionId(def.getId());
        v1.setVersion(1);
        v1.setDescription(def.getDescription());
        v1.setStatus(0);
        v1.setBpmnXml(EMPTY_BPMN);
        versionMapper.insert(v1);

        return toDefinitionResponse(def);
    }

    @Override
    @Transactional
    public FlowDefinitionResponse updateDefinition(Long id, FlowDefinitionUpdateRequest request) {
        FlowDefinition def = getDefinition(id);
        if (request.getName() != null) {
            def.setName(request.getName());
        }
        if (request.getCategory() != null) {
            def.setCategory(request.getCategory());
        }
        if (request.getDescription() != null) {
            def.setDescription(request.getDescription());
        }
        baseMapper.updateById(def);
        return toDefinitionResponse(def);
    }

    @Override
    @Transactional
    public FlowDefinition deleteDefinition(Long id) {
        FlowDefinition def = getDefinition(id);

        // 校验：有关联版本时拒绝删除
        LambdaQueryWrapper<FlowVersion> versionCheck = new LambdaQueryWrapper<>();
        versionCheck.eq(FlowVersion::getDefinitionId, id);
        if (versionMapper.selectCount(versionCheck) > 0) {
            throw new BizException("validation.flow.hasversion");
        }

        baseMapper.deleteById(id);
        return def;
    }

    private FlowDefinitionResponse toDefinitionResponse(FlowDefinition def) {
        FlowDefinitionResponse resp = new FlowDefinitionResponse();
        resp.setId(def.getId());
        resp.setFlowKey(def.getFlowKey());
        resp.setName(def.getName());
        resp.setCategory(def.getCategory());
        resp.setDescription(def.getDescription());
        resp.setLatestVersion(def.getLatestVersion());
        resp.setLastDeployedAt(def.getLastDeployedAt());
        resp.setCreateBy(def.getCreateBy());
        resp.setUpdateBy(def.getUpdateBy());
        resp.setCreateTime(def.getCreateTime());
        resp.setUpdateTime(def.getUpdateTime());
        return resp;
    }
}