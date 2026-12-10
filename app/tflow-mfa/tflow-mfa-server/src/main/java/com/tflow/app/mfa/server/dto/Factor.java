package com.tflow.app.mfa.server.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tflow.app.mfa.server.entity.SysMfaFactor;
import lombok.Data;

import java.util.Date;

/**
 * MFA 因子响应（{@code API.md §14} 公共资源 {@code Factor}）。
 *
 * <p>字段命名严格对齐文档；{@code status} 仅在 {@link FactorStatus#BOUND} 时出现在 {@code GET /factors} 响应中。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Factor {

    /** 因子主键 */
    private Long id;

    /** 因子类型 */
    private FactorType factorType;

    /** 因子名称（如 {@code iPhone 15} / {@code 邮箱验证码} / {@code 短信验证码}） */
    private String factorName;

    /** 因子目标：TOTP 写设备名、EMAIL 写邮箱、PHONE 写手机号 */
    private String target;

    /** 因子状态（{@code GET /factors} 列表只含 {@link FactorStatus#BOUND}） */
    private FactorStatus status;

    /** 激活时间（{@code status=BOUND} 时有值） */
    private Date enrolledAt;

    /** 最近一次用于校验登录的时间（可选） */
    private Date lastUsedAt;

    /** 创建时间 */
    private Date createTime;

    /** 更新时间 */
    private Date updateTime;

    public static Factor from(SysMfaFactor entity) {
        Factor f = new Factor();
        f.id = entity.getId();
        f.factorType = parseType(entity.getFactorType());
        f.factorName = entity.getFactorName();
        f.target = entity.getDestination();
        f.status = FactorStatus.of(entity.getStatus());
        f.enrolledAt = entity.getEnrolledAt();
        f.lastUsedAt = entity.getLastUsedAt();
        f.createTime = entity.getCreateTime();
        f.updateTime = entity.getUpdateTime();
        return f;
    }

    private static FactorType parseType(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return FactorType.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
