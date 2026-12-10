package com.tflow.app.mfa.server.controller;

import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.struct.Result;
import com.tflow.app.mfa.server.dto.AuditLogItemResponse;
import com.tflow.app.mfa.server.dto.CreateFactorTemplateRequest;
import com.tflow.app.mfa.server.dto.FactorTemplateResponse;
import com.tflow.app.mfa.server.dto.UpdateFactorTemplateRequest;
import com.tflow.app.mfa.server.service.SysMfaAuditLogService;
import com.tflow.app.mfa.server.service.SysMfaFactorTemplateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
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

import java.util.Date;
import java.util.List;

/**
 * MFA 管理端点（{@code mfa-api.md} §6）。
 *
 * <p>全部端点需要 {@code super_admin} 角色 —— 新版「系统管理」模块的
 * {@code role.role_code}（小写下划线风格，见 {@code role} 表种子数据）。
 * 鉴权走新表 {@code role} / {@code role_perm}，不再用老版的 {@code sys_role}。
 *
 * <p>路径前缀：{@code /api/admin/mfa}。
 */
@RestController
@RequestMapping("/api/admin/mfa")
@PreAuthorize("hasRole('super_admin')")
@RequiredArgsConstructor
public class MfaAdminController {

    private final SysMfaAuditLogService auditLogService;
    private final SysMfaFactorTemplateService templateService;

    @Value("${mfa.audit.page-size-default:20}")
    private int pageSizeDefault;

    @Value("${mfa.audit.page-size-max-admin:200}")
    private int pageSizeMaxAdmin;

    // ================================================================
    // §6.1 管理员全局审计查询
    // ================================================================

    @GetMapping("/audit-log")
    public Result<PageResponse<AuditLogItemResponse>> listAuditLog(
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String outcome,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Date start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Date end,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(required = false) Integer size) {

        int effectiveSize = clampSize(size, pageSizeMaxAdmin);
        PageResponse<AuditLogItemResponse> data = auditLogService.listForAdmin(
                userId, action, outcome, start, end, page, effectiveSize);
        return Result.ok(data);
    }

    // ================================================================
    // §6.2 模板列表
    // ================================================================

    @GetMapping("/factor-templates")
    public Result<List<FactorTemplateResponse>> listTemplates(
            @RequestParam(required = false) String appName,
            @RequestParam(required = false) Integer enabled) {
        return Result.ok(templateService.listTemplates(appName, enabled));
    }

    // ================================================================
    // §6.3 创建模板
    // ================================================================

    @PostMapping("/factor-templates")
    @ResponseStatus(HttpStatus.CREATED)
    public Result<FactorTemplateResponse> createTemplate(
            @Valid @RequestBody CreateFactorTemplateRequest request) {
        return Result.ok(templateService.createTemplate(request));
    }

    // ================================================================
    // §6.4 更新模板
    // ================================================================

    @PutMapping("/factor-templates/{id}")
    public Result<FactorTemplateResponse> updateTemplate(
            @PathVariable Long id,
            @Valid @RequestBody UpdateFactorTemplateRequest request) {
        return Result.ok(templateService.updateTemplate(id, request));
    }

    // ================================================================
    // §6.5 删除模板
    // ================================================================

    @DeleteMapping("/factor-templates/{id}")
    public Result<Void> deleteTemplate(@PathVariable Long id) {
        templateService.deleteTemplate(id);
        return Result.ok(null);
    }

    // ================================================================

    private int clampSize(Integer size, int max) {
        if (size == null || size <= 0) {
            return pageSizeDefault;
        }
        return Math.min(size, max);
    }
}