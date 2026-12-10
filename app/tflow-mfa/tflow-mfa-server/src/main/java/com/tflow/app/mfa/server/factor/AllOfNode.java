package com.tflow.app.mfa.server.factor;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 因子表达式 allOf 节点 —— 所有子节点都满足才匹配。
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = false)
public class AllOfNode extends AuthFactorNode {

    private List<AuthFactorNode> factors;

    @Override
    public String op() {
        return "allOf";
    }
}