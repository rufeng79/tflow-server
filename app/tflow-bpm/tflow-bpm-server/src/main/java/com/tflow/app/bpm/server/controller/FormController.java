package com.tflow.app.bpm.server.controller;

import com.tflow.app.bpm.server.dto.FormCreateRequest;
import com.tflow.app.bpm.server.dto.FormResponse;
import com.tflow.app.bpm.server.dto.FormUpdateRequest;
import com.tflow.app.bpm.server.entity.SysForm;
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
@RequestMapping("/api/bpm-server")
@RequiredArgsConstructor
public class FormController {

    private final SysFormService formService;

    /**
     * §12.1 按版本分页列表单（嵌套路径）
     */
    @GetMapping("/flow/{flowId}/version/{versionId}/forms")
    @UserIdToUsername
    @PreAuthorize("hasAuthority('bpm:api:form:list')")
    public Result<PageResponse<FormResponse>> listForms(@PathVariable Long flowId,
                                                       @PathVariable Long versionId,
                                                       @RequestParam(defaultValue = "1") long page,
                                                       @RequestParam(defaultValue = "10") long size) {
        var pageResult = formService.listForms(flowId, versionId, page, size);
        List<FormResponse> mapped = pageResult.getRecords().stream()
                .map(this::toResponse)
                .toList();
        return Result.ok(new PageResponse<>(mapped,
                (int) pageResult.getCurrent(),
                (int) pageResult.getSize(),
                pageResult.getTotal()));
    }

    /**
     * §12.2 表单详情
     */
    @GetMapping("/form/{id}")
    @UserIdToUsername
    @PreAuthorize("hasAuthority('bpm:api:form:detail')")
    public Result<FormResponse> getForm(@PathVariable Long id) {
        return Result.ok(toResponse(formService.getForm(id)));
    }

    /**
     * §12.3 在指定版本下创建表单（嵌套路径）
     */
    @PostMapping("/flow/{flowId}/version/{versionId}/form")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('bpm:api:form:create')")
    public Result<FormResponse> createForm(@PathVariable Long flowId,
                                           @PathVariable Long versionId,
                                           @Valid @RequestBody FormCreateRequest request) {
        SysForm form = formService.createForm(flowId, versionId, request);
        return Result.ok(toResponse(form));
    }

    /**
     * §12.4 更新表单元数据
     */
    @PutMapping("/form/{id}")
    @PreAuthorize("hasAuthority('bpm:api:form:update')")
    public Result<FormResponse> updateForm(@PathVariable Long id,
                                           @Valid @RequestBody FormUpdateRequest request) {
        SysForm form = formService.updateForm(id, request);
        return Result.ok(toResponse(form));
    }

    /**
     * §12.5 删除表单
     */
    @DeleteMapping("/form/{id}")
    @PreAuthorize("hasAuthority('bpm:api:form:delete')")
    public Result<FormResponse> deleteForm(@PathVariable Long id) {
        SysForm form = formService.deleteForm(id);
        return Result.ok(toResponse(form));
    }

    /**
     * §12.6 保存表单设计器产出的 schema JSON
     */
    @PutMapping("/form/{id}/schema")
    @PreAuthorize("hasAuthority('bpm:api:form:save-schema')")
    public Result<FormResponse> saveSchema(@PathVariable Long id,
                                           @RequestBody String schemaJson) {
        SysForm form = formService.saveSchema(id, schemaJson);
        return Result.ok(toResponse(form));
    }

    // ==================== 私有方法 ====================

    private FormResponse toResponse(SysForm form) {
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