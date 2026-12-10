package com.tflow.app.mfa.api.dto;

/**
 * MFA 因子状态。
 *
 * <p>与 {@code app/tflow-mfa/.../dto/FactorStatus} 字段一一对应：
 * <ul>
 *     <li>{@code 0} — DISABLED（禁用）</li>
 *     <li>{@code 1} — BOUND（已绑定 / 启用）</li>
 *     <li>{@code 2} — PENDING（待激活 — enroll 后未 verify）</li>
 * </ul>
 */
public enum FactorStatus {

    DISABLED(0),
    BOUND(1),
    PENDING(2);

    private final int code;

    FactorStatus(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }

    public static FactorStatus of(Integer code) {
        if (code == null) {
            return null;
        }
        for (FactorStatus s : values()) {
            if (s.code == code) {
                return s;
            }
        }
        return null;
    }
}