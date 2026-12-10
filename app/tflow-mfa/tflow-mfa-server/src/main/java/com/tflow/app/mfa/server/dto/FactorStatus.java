package com.tflow.app.mfa.server.dto;

/**
 * MFA 因子状态（{@code API.md §14} 公共资源 {@code FactorStatus}）。
 *
 * <ul>
 *     <li>{@link #BOUND} = 1 — 已绑定，当前用户在用（{@code GET /factors} 仅返回此状态）</li>
 *     <li>{@link #PENDING} = 2 — 待激活，已发起 {@code enroll} 还未 {@code verify}</li>
 * </ul>
 *
 * <p>值与 {@code mfa_factor.status} 列直接对应，便于按数值比较与索引。
 */
public enum FactorStatus {

    BOUND(1),
    PENDING(2);

    private final int code;

    FactorStatus(int code) {
        this.code = code;
    }

    public int code() {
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
        throw new IllegalArgumentException("Unknown FactorStatus code: " + code);
    }
}
