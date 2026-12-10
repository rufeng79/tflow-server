package com.tflow.app.mfa.server.dto;

import com.tflow.app.mfa.server.entity.SysMfaAuditLog;
import lombok.Data;

import java.util.Date;

/**
 * 审计日志条目响应（{@code mfa-api.md} §5.1 / §6.1）。
 *
 * <p>{@code userId} 始终返回：用户自助场景下与当前用户相同，管理员场景下展示真实用户。
 */
@Data
public class AuditLogItemResponse {

    private Long id;

    /** 当前用户场景下恒等于 {@code @AuthenticationPrincipal userId}；管理员场景下展示真实用户 */
    private Long userId;

    private Long challengeId;

    private Long factorId;

    private String factorType;

    private String factorName;

    private String action;

    private String outcome;

    private String failureReason;

    private String clientIp;

    private String sourceApp;

    private Date createTime;

    public static AuditLogItemResponse from(SysMfaAuditLog entity) {
        AuditLogItemResponse resp = new AuditLogItemResponse();
        resp.setId(entity.getId());
        resp.setUserId(entity.getUserId());
        resp.setChallengeId(entity.getChallengeId());
        resp.setFactorId(entity.getFactorId());
        resp.setFactorType(entity.getFactorType());
        resp.setFactorName(entity.getFactorName());
        resp.setAction(entity.getAction());
        resp.setOutcome(entity.getOutcome());
        resp.setFailureReason(entity.getFailureReason());
        resp.setClientIp(entity.getClientIp());
        resp.setSourceApp(entity.getSourceApp());
        resp.setCreateTime(entity.getCreateTime());
        return resp;
    }
}