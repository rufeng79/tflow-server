package com.tflow.app.bpm.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.bpm.server.dto.FormCreateRequest;
import com.tflow.app.bpm.server.dto.FormUpdateRequest;
import com.tflow.app.bpm.server.entity.FlowVersion;
import com.tflow.app.bpm.server.entity.SysForm;
import com.tflow.app.bpm.server.mapper.normal.FlowVersionMapper;
import com.tflow.app.bpm.server.mapper.normal.SysFormMapper;
import com.tflow.app.bpm.server.service.FlowDefinitionService;
import com.tflow.app.bpm.server.service.FlowVersionService;
import com.tflow.app.bpm.server.service.SysFormService;
import com.tflow.web.exception.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SysFormServiceImpl
        extends ServiceImpl<SysFormMapper, SysForm>
        implements SysFormService {

    private final FlowDefinitionService definitionService;
    private final FlowVersionService versionService;
    private final FlowVersionMapper versionMapper;
    private final ObjectMapper objectMapper;

    @Override
    public Page<SysForm> listForms(Long flowId, Long versionId, long page, long size) {
        // 校验流程与版本存在性
        definitionService.getDefinition(flowId);
        versionService.getVersion(versionId);

        LambdaQueryWrapper<SysForm> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysForm::getFlowId, flowId)
                .eq(SysForm::getVersionId, versionId)
                .orderByDesc(SysForm::getId);
        return baseMapper.selectPage(new Page<>(page, size), wrapper);
    }

    @Override
    public List<SysForm> listAllForms(Long flowId, Long versionId) {
        // 校验流程与版本存在性
        definitionService.getDefinition(flowId);
        versionService.getVersion(versionId);

        LambdaQueryWrapper<SysForm> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysForm::getFlowId, flowId)
                .eq(SysForm::getVersionId, versionId)
                .orderByAsc(SysForm::getId);
        return baseMapper.selectList(wrapper);
    }

    @Override
    public SysForm getForm(Long id) {
        SysForm form = baseMapper.selectById(id);
        if (form == null) {
            throw new BizException("validation.form.notfound");
        }
        return form;
    }

    @Override
    @Transactional
    public SysForm createForm(Long flowId, Long versionId, FormCreateRequest request) {
        // 校验流程与版本存在性
        definitionService.getDefinition(flowId);
        versionService.getVersion(versionId);

        // 校验 form_key 在同一 versionId 下唯一
        LambdaQueryWrapper<SysForm> keyCheck = new LambdaQueryWrapper<>();
        keyCheck.eq(SysForm::getVersionId, versionId)
                .eq(SysForm::getFormKey, request.getFormKey());
        if (baseMapper.selectCount(keyCheck) > 0) {
            throw new BizException("validation.formkey.exists");
        }

        SysForm form = new SysForm();
        form.setFlowId(flowId);
        form.setVersionId(versionId);
        form.setFormKey(request.getFormKey());
        form.setName(request.getName());
        form.setDescription(request.getDescription());
        baseMapper.insert(form);
        return form;
    }

    @Override
    @Transactional
    public SysForm updateForm(Long id, FormUpdateRequest request) {
        SysForm form = getForm(id);

        if (request.getFormKey() != null) {
            // 若 formKey 变更，校验新值在同一 versionId 下唯一
            if (!request.getFormKey().equals(form.getFormKey())) {
                LambdaQueryWrapper<SysForm> keyCheck = new LambdaQueryWrapper<>();
                keyCheck.eq(SysForm::getVersionId, form.getVersionId())
                        .eq(SysForm::getFormKey, request.getFormKey())
                        .ne(SysForm::getId, id);
                if (baseMapper.selectCount(keyCheck) > 0) {
                    throw new BizException("validation.formkey.exists");
                }
            }
            form.setFormKey(request.getFormKey());
        }
        if (request.getName() != null) {
            form.setName(request.getName());
        }
        if (request.getDescription() != null) {
            form.setDescription(request.getDescription());
        }
        baseMapper.updateById(form);
        return form;
    }

    @Override
    @Transactional
    public SysForm deleteForm(Long id) {
        SysForm form = getForm(id);
        // 表单被删了，指向它的初始表单引用要清掉 —— 否则版本上挂着一个不存在的表单
        versionMapper.update(null, new LambdaUpdateWrapper<FlowVersion>()
                .set(FlowVersion::getInitialFormId, null)
                .eq(FlowVersion::getInitialFormId, id));
        baseMapper.deleteById(id);
        return form;
    }

    @Override
    @Transactional
    public SysForm saveSchema(Long id, String schemaJson) {
        SysForm form = getForm(id);

        form.setFormSchema(schemaJson);

        baseMapper.updateById(form);
        return form;
    }
}