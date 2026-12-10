package com.tflow.app.mfa.server.factor;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * 因子表达式叶子节点 —— 表示对单一因子类型的硬性要求。
 *
 * <p>{@code type} 取值见 {@link com.tflow.app.mfa.server.entity.SysMfaFactor} 的
 * {@code TYPE_TOTP / TYPE_EMAIL_CODE / TYPE_SMS_CODE / TYPE_WEBAUTHN / TYPE_BACKUP_CODE}。
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = false)
public class FactorNode extends AuthFactorNode {

    private String type;

    @Override
    public String op() {
        return "factor";
    }
}