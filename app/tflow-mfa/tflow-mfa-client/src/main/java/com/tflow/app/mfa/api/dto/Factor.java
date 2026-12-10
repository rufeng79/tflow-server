package com.tflow.app.mfa.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/**
 * MFA 因子响应。
 *
 * <p>与 {@code app/tflow-mfa/.../dto/Factor} 对齐但字段精简为消费方
 * （auth-server）关心项（factorId / factorType / status）；其余字段
 * （target / enrolledAt / lastUsedAt / createTime / updateTime）auth-server 不需要，
 * 避免 DTO 跨模块同步维护成本。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Factor {

    /** 因子主键 */
    private Long id;

    /** 因子类型 */
    private FactorType factorType;

    /** 因子状态 */
    private FactorStatus status;
}