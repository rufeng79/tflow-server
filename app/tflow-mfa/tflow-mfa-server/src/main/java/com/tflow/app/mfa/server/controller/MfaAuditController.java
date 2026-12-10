package com.tflow.app.mfa.server.controller;

import com.tflow.function.common.security.UserUtils;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.struct.Result;
import com.tflow.app.mfa.server.dto.AuditLogItemResponse;
import com.tflow.app.mfa.server.service.SysMfaAuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Date;

/**
 * MFA 审计日志查询（{@code mfa-api.md} §5.1）。
 *
 * <p>用户自助端点：自动以当前登录用户 ID 过滤。
 * <br>路径前缀：{@code /api/mfa-server/audit-log}。
 */
@RestController
@RequestMapping("/api/mfa-server/audit-log")
@RequiredArgsConstructor
public class MfaAuditController {

    private final SysMfaAuditLogService auditLogService;

    @Value("${mfa.audit.page-size-default:20}")
    private int pageSizeDefault;

    @Value("${mfa.audit.page-size-max-user:100}")
    private int pageSizeMaxUser;

    /**
     * §5.1 当前用户的 MFA 审计日志。
     */
    @GetMapping
    public Result<PageResponse<AuditLogItemResponse>> listCurrentUserAuditLog(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String outcome,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Date start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Date end,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(required = false) Integer size) {

        int effectiveSize = clampSize(size, pageSizeMaxUser);
        PageResponse<AuditLogItemResponse> data = auditLogService.listForCurrentUser(
                UserUtils.currentUserId(), action, outcome, start, end, page, effectiveSize);
        return Result.ok(data);
    }

    private int clampSize(Integer size, int max) {
        if (size == null || size <= 0) {
            return pageSizeDefault;
        }
        return Math.min(size, max);
    }
}