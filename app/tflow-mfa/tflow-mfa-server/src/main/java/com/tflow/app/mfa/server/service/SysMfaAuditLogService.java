package com.tflow.app.mfa.server.service;

import com.tflow.function.common.struct.PageResponse;
import com.tflow.app.mfa.server.dto.AuditLogItemResponse;

import java.util.Date;

/**
 * MFA 审计日志查询（{@code mfa-api.md} §5 / §6.1）。
 *
 * <p>本表 insert-only：service 只暴露查询方法，不提供 save / update / delete。
 */
public interface SysMfaAuditLogService {

    /**
     * §5.1 当前用户自助审计查询。
     *
     * @param userId  当前登录用户 ID
     * @param action  可选动作过滤（{@link com.tflow.app.mfa.server.entity.SysMfaAuditLog#ACTION_ENROLL} 等）
     * @param outcome 可选结果过滤（{@link com.tflow.app.mfa.server.entity.SysMfaAuditLog#OUTCOME_SUCCESS}/{@code FAILURE}）
     * @param start   可选起始时间（{@code create_time >= start}）
     * @param end     可选结束时间（{@code create_time < end}）
     * @param page    页码（从 1 开始）
     * @param size    每页条数（已由 controller 校验上限）
     */
    PageResponse<AuditLogItemResponse> listForCurrentUser(Long userId, String action, String outcome,
                                                          Date start, Date end,
                                                          int page, int size);

    /**
     * §6.1 管理员全局审计查询。
     *
     * @param userId  可选用户 ID 过滤
     * @param action  可选动作过滤
     * @param outcome 可选结果过滤
     * @param start   可选起始时间
     * @param end     可选结束时间
     * @param page    页码（从 1 开始）
     * @param size    每页条数（已由 controller 校验上限）
     */
    PageResponse<AuditLogItemResponse> listForAdmin(Long userId, String action, String outcome,
                                                    Date start, Date end,
                                                    int page, int size);
}