package com.tflow.app.bpm.server.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tflow.app.bpm.server.dto.FlowDefinitionCreateRequest;
import com.tflow.app.bpm.server.dto.FlowDefinitionResponse;
import com.tflow.app.bpm.server.dto.FlowDefinitionUpdateRequest;
import com.tflow.app.bpm.server.dto.FlowAuthResponse;
import com.tflow.app.bpm.server.dto.FlowAuthSaveRequest;
import com.tflow.app.bpm.server.dto.FlowAuthSubject;
import com.tflow.app.bpm.server.dto.FlowVersionResponse;
import com.tflow.app.bpm.server.dto.FlowVersionUpdateRequest;
import com.tflow.app.bpm.server.dto.FlowVersionXmlResponse;
import com.tflow.app.bpm.server.dto.FlowVersionXmlUpdateRequest;
import com.tflow.app.bpm.server.dto.FormResponse;
import com.tflow.app.bpm.server.entity.FlowDefinition;
import com.tflow.app.bpm.server.entity.FlowVersion;
import com.tflow.app.bpm.server.entity.SysForm;
import com.tflow.app.bpm.server.service.FlowAuthService;
import com.tflow.app.bpm.server.service.FlowDefinitionService;
import com.tflow.app.bpm.server.service.FlowVersionService;
import com.tflow.app.bpm.server.service.SysFormService;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.struct.Result;
import com.tflow.web.annotation.UserIdToUsername;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/bpm-server/flow")
@RequiredArgsConstructor
public class FlowController {

    private final FlowDefinitionService definitionService;
    private final FlowVersionService versionService;
    private final SysFormService formService;
    private final FlowAuthService flowAuthService;

    /**
     * 11.1 查询流程定义列表
     */
    @GetMapping("/definitions")
    @UserIdToUsername
    @PreAuthorize("hasAuthority('bpm:api:list')")
    public Result<PageResponse<FlowDefinitionResponse>> listDefinitions(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String flowKey,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        Page<FlowDefinition> pageResult = definitionService.listDefinitions(name, flowKey, category, page, size);
        List<FlowDefinitionResponse> list = pageResult.getRecords().stream()
                .map(this::toDefinitionResponse).toList();
        PageResponse<FlowDefinitionResponse> response = new PageResponse<>(
                list,
                (int) pageResult.getCurrent(),
                (int) pageResult.getSize(),
                pageResult.getTotal()
        );
        return Result.ok(response);
    }

    /**
     * 11.2 查询流程定义详情
     */
    @GetMapping("/definition/{id}")
    @UserIdToUsername
    @PreAuthorize("hasAuthority('bpm:api:detail')")
    public Result<FlowDefinitionResponse> getDefinition(@PathVariable Long id) {
        return Result.ok(toDefinitionResponse(definitionService.getDefinition(id)));
    }

    /**
     * 11.3 创建流程定义
     */
    @PostMapping("/definition")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('bpm:api:create')")
    public Result<FlowDefinitionResponse> createDefinition(@Valid @RequestBody FlowDefinitionCreateRequest request) {
        return Result.ok(definitionService.createDefinition(request));
    }

    /**
     * 11.4 更新流程定义
     */
    @PutMapping("/definition/{id}")
    @PreAuthorize("hasAuthority('bpm:api:update')")
    public Result<FlowDefinitionResponse> updateDefinition(
            @PathVariable Long id,
            @Valid @RequestBody FlowDefinitionUpdateRequest request) {
        return Result.ok(definitionService.updateDefinition(id, request));
    }

    /**
     * 11.5 删除流程定义
     */
    @DeleteMapping("/definition/{id}")
    @PreAuthorize("hasAuthority('bpm:api:delete')")
    public Result<FlowDefinitionResponse> deleteDefinition(@PathVariable Long id) {
        FlowDefinition def = definitionService.deleteDefinition(id);
        return Result.ok(toDefinitionResponse(def));
    }

    /**
     * 11.6 查询版本列表
     */
    @GetMapping("/definition/{id}/versions")
    @UserIdToUsername
    @PreAuthorize("hasAuthority('bpm:api:versions')")
    public Result<List<FlowVersionResponse>> listVersions(@PathVariable Long id) {
        List<FlowVersionResponse> list = versionService.listVersions(id).stream()
                .map(this::toVersionResponse).toList();
        return Result.ok(list);
    }

    /**
     * 11.7 新建版本（基于最新）
     */
    @PostMapping("/definition/{id}/version")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('bpm:api:new-version')")
    public Result<FlowVersionResponse> createVersion(@PathVariable Long id) {
        return Result.ok(versionService.createVersionFromLatest(id));
    }

    /**
     * 11.8 复制版本
     */
    @PostMapping("/version/{id}/copy")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('bpm:api:copy-version')")
    public Result<FlowVersionResponse> copyVersion(@PathVariable Long id) {
        return Result.ok(versionService.copyVersion(id));
    }

    /**
     * 11.9 查询版本详情
     */
    @GetMapping("/version/{id}")
    @UserIdToUsername
    @PreAuthorize("hasAuthority('bpm:api:version-detail')")
    public Result<FlowVersionResponse> getVersion(@PathVariable Long id) {
        return Result.ok(versionService.getVersion(id));
    }

    /**
     * 11.10 查询版本 XML
     */
    @GetMapping("/version/{id}/xml")
    @PreAuthorize("hasAuthority('bpm:api:version-xml')")
    public Result<FlowVersionXmlResponse> getVersionXml(@PathVariable Long id) {
        return Result.ok(versionService.getVersionXml(id));
    }

    /**
     * 11.11 保存版本 XML
     */
    @PutMapping("/version/{id}/xml")
    @PreAuthorize("hasAuthority('bpm:api:version-xml-save')")
    public Result<FlowVersionResponse> saveVersionXml(
            @PathVariable Long id,
            @Valid @RequestBody FlowVersionXmlUpdateRequest request) {
        return Result.ok(versionService.saveVersionXml(id, request));
    }

    /**
     * 11.12 部署版本
     */
    @PostMapping("/version/{id}/deploy")
    @PreAuthorize("hasAuthority('bpm:api:deploy')")
    public Result<FlowVersionResponse> deployVersion(@PathVariable Long id) {
        return Result.ok(versionService.deployVersion(id));
    }

    /**
     * 11.13 挂起版本
     */
    @PostMapping("/version/{id}/suspend")
    @PreAuthorize("hasAuthority('bpm:api:suspend')")
    public Result<FlowVersionResponse> suspendVersion(@PathVariable Long id) {
        return Result.ok(versionService.suspendVersion(id));
    }

    /**
     * 11.14 激活版本
     */
    @PostMapping("/version/{id}/activate")
    @PreAuthorize("hasAuthority('bpm:api:activate')")
    public Result<FlowVersionResponse> activateVersion(@PathVariable Long id) {
        return Result.ok(versionService.activateVersion(id));
    }

    /**
     * 11.15 删除版本（仅草稿版本可删）
     */
    @DeleteMapping("/version/{id}")
    @PreAuthorize("hasAuthority('bpm:api:version-delete')")
    public Result<FlowVersionResponse> deleteVersion(@PathVariable Long id) {
        return Result.ok(versionService.deleteVersion(id));
    }

    /**
     * 11.16 更新版本描述
     */
    @PutMapping("/version/{id}")
    @PreAuthorize("hasAuthority('bpm:api:version-update')")
    public Result<FlowVersionResponse> updateVersion(
            @PathVariable Long id,
            @Valid @RequestBody FlowVersionUpdateRequest request) {
        return Result.ok(versionService.updateVersion(id, request));
    }

    /**
     * §12.1.1 查询版本下全部表单（不分页，专供节点配置面板「表单 Key」下拉）
     */
    @GetMapping("/{flowId}/version/{versionId}/forms/all")
    @PreAuthorize("hasAuthority('bpm:api:form:all')")
    public Result<List<FormResponse>> listAllForms(@PathVariable Long flowId,
                                                   @PathVariable Long versionId) {
        List<SysForm> forms = formService.listAllForms(flowId, versionId);
        List<FormResponse> mapped = forms.stream()
                .map(this::toFormResponse)
                .toList();
        return Result.ok(mapped);
    }

    // ==================== 流程授权 ====================

    /**
     * 查询某个流程定义的授权名单（岗位 + 用户）
     */
    @GetMapping("/definition/{id}/auths")
    @PreAuthorize("hasAuthority('bpm:api:auth')")
    public Result<FlowAuthResponse> getFlowAuth(@PathVariable Long id) {
        return Result.ok(flowAuthService.getAuth(id));
    }

    /**
     * 保存授权名单 —— 整份替换：请求里没有的岗位 / 用户会被移除
     */
    @PutMapping("/definition/{id}/auths")
    @PreAuthorize("hasAuthority('bpm:api:auth')")
    public Result<FlowAuthResponse> saveFlowAuth(@PathVariable Long id,
                                                 @RequestBody FlowAuthSaveRequest request) {
        return Result.ok(flowAuthService.saveAuth(id, request));
    }

    /**
     * 岗位候选 —— 授权抽屉「岗位授权」页签的下拉数据
     */
    @GetMapping("/auth-candidates/posts")
    @PreAuthorize("hasAuthority('bpm:api:auth')")
    public Result<List<FlowAuthSubject>> listAuthPostCandidates() {
        return Result.ok(flowAuthService.listPostOptions());
    }

    /**
     * 用户候选 —— 授权抽屉「用户授权」页签的搜索数据
     */
    @GetMapping("/auth-candidates/users")
    @PreAuthorize("hasAuthority('bpm:api:auth')")
    public Result<List<FlowAuthSubject>> searchAuthUserCandidates(
            @RequestParam(required = false) String keyword) {
        return Result.ok(flowAuthService.searchUsers(keyword));
    }

    // ==================== 私有映射 ====================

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

    private FlowVersionResponse toVersionResponse(FlowVersion version) {
        FlowVersionResponse resp = new FlowVersionResponse();
        resp.setId(version.getId());
        resp.setDefinitionId(version.getDefinitionId());
        resp.setVersion(version.getVersion());
        resp.setDescription(version.getDescription());
        resp.setInitialFormId(version.getInitialFormId());
        resp.setStatus(version.getStatus());
        resp.setBpmnXml(version.getBpmnXml());
        resp.setFlowableDeploymentId(version.getFlowableDeploymentId());
        resp.setFlowableProcessDefId(version.getFlowableProcessDefId());
        resp.setDeployedAt(version.getDeployedAt());
        resp.setSuspendedAt(version.getSuspendedAt());
        resp.setCreateBy(version.getCreateBy());
        resp.setUpdateBy(version.getUpdateBy());
        resp.setCreateTime(version.getCreateTime());
        resp.setUpdateTime(version.getUpdateTime());
        return resp;
    }

    private FormResponse toFormResponse(SysForm form) {
        FormResponse resp = new FormResponse();
        resp.setId(form.getId());
        resp.setFlowId(form.getFlowId());
        resp.setVersionId(form.getVersionId());
        resp.setFormKey(form.getFormKey());
        resp.setName(form.getName());
        resp.setDescription(form.getDescription());
        resp.setFormSchema(form.getFormSchema());
        resp.setCreateBy(form.getCreateBy());
        resp.setCreateByName(null);
        resp.setUpdateBy(form.getUpdateBy());
        resp.setUpdateByName(null);
        resp.setCreateTime(form.getCreateTime());
        resp.setUpdateTime(form.getUpdateTime());
        return resp;
    }
}