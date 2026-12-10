package com.tflow.app.bpm.server.support.expression;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import tools.jackson.databind.JsonNode;

/**
 * 前端写入 BPMN 的表达式信封。
 *
 * <pre>
 * {
 *   "expressionType": "sequenceFlowCondition",
 *   "params": { ... }        // 具体类型自己的参数，原样透传给对应的 bean 方法
 * }
 * </pre>
 *
 * <p>{@code params} 保持为 {@link JsonNode}：不同类型可以有不同的结构，
 * 由 {@link BpmExpressionType} 决定怎么把它拼进最终表达式。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ExpressionEnvelope {

    /** 见 {@link BpmExpressionType} 的 code */
    private String expressionType;

    /** 该类型的参数，序列化后作为字面量传给 bean 方法 */
    private JsonNode params;
}
