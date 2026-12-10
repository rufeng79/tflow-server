package com.tflow.app.mfa.server.dto;

import lombok.Data;

/**
 * 管理员解绑指定用户 MFA 的结果。
 */
@Data
public class AdminUnbindMfaResponse {

    private Long userId;

    /**
     * 实际删除的因子数量；0 表示该用户没有绑定任何 MFA。
     */
    private int removedCount;
}
