package com.tflow.app.mfa.server.factor;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * 因子表达式树节点（{@code mfa-design.md} §4）。
 *
 * <p>JSON 形态：
 * <pre>
 *   { "op": "anyOf", "factors": [ ... ] }
 *   { "op": "allOf", "factors": [ ... ] }
 *   { "op": "factor", "type": "TOTP" }
 * </pre>
 *
 * <p>通过 Jackson {@code @JsonTypeInfo(use = NAME, property = "op")} 实现多态：
 * 子类注册名 = {@code anyOf / allOf / factor}，与 JSON 的 {@code op} 字段对应。
 *
 * <p>校验策略：本期只做结构合法性校验（op ∈ {anyOf, allOf, factor}，
 * factor 的 type ∈ {TOTP, EMAIL_CODE, SMS_CODE, WEBAUTHN, BACKUP_CODE}，
 * anyOf / allOf 的 factors 非空）；evaluator 留作 §1 §3 实际匹配时实现。
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "op", visible = true)
@JsonSubTypes({
        @JsonSubTypes.Type(value = AnyOfNode.class, name = "anyOf"),
        @JsonSubTypes.Type(value = AllOfNode.class, name = "allOf"),
        @JsonSubTypes.Type(value = FactorNode.class, name = "factor"),
})
public abstract class AuthFactorNode {

    /** 子类注册名（对应 JSON {@code op} 字段）；用于结构校验 */
    public abstract String op();
}