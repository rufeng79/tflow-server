package com.tflow.app.bpm.server.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.tflow.app.bpm.server.dto.FlowVersionResponse;
import com.tflow.app.bpm.server.dto.FlowVersionUpdateRequest;
import com.tflow.app.bpm.server.dto.FlowVersionXmlResponse;
import com.tflow.app.bpm.server.dto.FlowVersionXmlUpdateRequest;
import com.tflow.app.bpm.server.entity.FlowVersion;

import java.util.List;

public interface FlowVersionService extends IService<FlowVersion> {

    List<FlowVersion> listVersions(Long definitionId);

    FlowVersionResponse getVersion(Long id);

    FlowVersionXmlResponse getVersionXml(Long id);

    FlowVersionResponse saveVersionXml(Long id, FlowVersionXmlUpdateRequest request);

    FlowVersionResponse createVersionFromLatest(Long definitionId);

    FlowVersionResponse copyVersion(Long versionId);

    FlowVersionResponse deployVersion(Long versionId);

    FlowVersionResponse suspendVersion(Long versionId);

    FlowVersionResponse activateVersion(Long versionId);

    FlowVersionResponse deleteVersion(Long versionId);

    /**
     * 11.16 更新版本描述
     */
    FlowVersionResponse updateVersion(Long id, FlowVersionUpdateRequest request);
}