package com.tflow.app.mfa.server.factor;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 因子表达式 anyOf 节点 —— 子节点任意一个满足即匹配。
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = false)
public class AnyOfNode extends AuthFactorNode {

    private List<AuthFactorNode> factors;

    @Override
    public String op() {
        return "anyOf";
    }
}