package com.tflow.app.bpm.server.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.IService;
import com.tflow.app.bpm.server.dto.FormCreateRequest;
import com.tflow.app.bpm.server.dto.FormUpdateRequest;
import com.tflow.app.bpm.server.entity.SysForm;

import java.util.List;

public interface SysFormService extends IService<SysForm> {

    Page<SysForm> listForms(Long flowId, Long versionId, long page, long size);

    List<SysForm> listAllForms(Long flowId, Long versionId);

    SysForm getForm(Long id);

    SysForm createForm(Long flowId, Long versionId, FormCreateRequest request);

    SysForm updateForm(Long id, FormUpdateRequest request);

    SysForm deleteForm(Long id);

    SysForm saveSchema(Long id, String request);
}