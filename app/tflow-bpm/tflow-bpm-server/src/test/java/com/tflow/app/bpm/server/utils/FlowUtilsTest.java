package com.tflow.app.bpm.server.utils;

import com.tflow.app.bpm.server.dto.ConditionNode;
import org.flowable.engine.delegate.DelegateExecution;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 流转条件求值：值永远是普通类型，不会被当成表达式
 */
class FlowUtilsTest {

    private FlowUtils flowUtils;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() throws Exception {
        objectMapper = new ObjectMapper();
        flowUtils = new FlowUtils();
        Field field = FlowUtils.class.getDeclaredField("objectMapper");
        field.setAccessible(true);
        field.set(flowUtils, objectMapper);
    }

    @Test
    @DisplayName("数字按 BigDecimal 比较，字符串形式的变量也能对上数字字面量")
    void comparesNumbers() {
        assertTrue(evaluate(rule("start_amount", "number", "ge", "20000"),
                Map.of("start_amount", "25000")));
        assertFalse(evaluate(rule("start_amount", "number", "ge", "20000"),
                Map.of("start_amount", "19999.99")));
        assertTrue(evaluate(rule("start_amount", "number", "in", "100,200,300"),
                Map.of("start_amount", 200)));
    }

    @Test
    @DisplayName("数字字段里填表达式不会被求值，只会被当成非法数字")
    void neverEvaluatesInjectedExpression() {
        String payload = "${T(java.lang.Runtime).getRuntime().exec('calc')}";
        // 变量值被注入一个表达式：按数字解析失败 → 不满足，且不抛异常
        assertFalse(evaluate(rule("start_amount", "number", "eq", payload),
                Map.of("start_amount", payload)));

        // 配置里的比较值被注入表达式：同样只是普通字符串
        assertFalse(evaluate(rule("start_amount", "number", "eq", "1"),
                Map.of("start_amount", payload)));
    }

    @Test
    @DisplayName("文本比较对单引号、注入串都按普通字符串处理")
    void comparesTextSafely() {
        assertTrue(evaluate(rule("applicant", "string", "eq", "O'Brien"),
                Map.of("applicant", "O'Brien")));
        assertTrue(evaluate(rule("applicant", "string", "contains", "Bri"),
                Map.of("applicant", "O'Brien")));

        String injected = "' or '1'='1";
        assertFalse(evaluate(rule("applicant", "string", "eq", injected),
                Map.of("applicant", "张三")));
        assertTrue(evaluate(rule("applicant", "string", "eq", injected),
                Map.of("applicant", injected)));
    }

    @Test
    @DisplayName("多选字段按逗号拼接后支持包含判断")
    void comparesCollections() {
        assertTrue(evaluate(rule("depts", "string", "contains", "财务部"),
                Map.of("depts", List.of("财务部", "人事部"))));
        assertFalse(evaluate(rule("depts", "string", "contains", "IT部"),
                Map.of("depts", List.of("财务部", "人事部"))));
    }

    @Test
    @DisplayName("变量缺失时一律不满足，包括「不等于」")
    void missingVariableNeverMatches() {
        assertFalse(evaluate(rule("amount", "number", "ne", "1"), Map.of()));
        assertFalse(evaluate(rule("name", "string", "ne", "张三"), Map.of()));
        assertFalse(evaluate(rule("flag", "boolean", "ne", "true"), Map.of()));
    }

    @Test
    @DisplayName("分组逻辑：all 全满足、any 任一满足")
    void evaluatesGroups() {
        ConditionNode all = group("all",
                rule("a", "number", "gt", "1"),
                rule("b", "string", "eq", "x"));
        assertTrue(evaluate(all, Map.of("a", 2, "b", "x")));
        assertFalse(evaluate(all, Map.of("a", 2, "b", "y")));

        ConditionNode any = group("any",
                rule("a", "number", "gt", "1"),
                rule("b", "string", "eq", "x"));
        assertTrue(evaluate(any, Map.of("a", 0, "b", "x")));
        assertFalse(evaluate(any, Map.of("a", 0, "b", "y")));
    }

    @Test
    @DisplayName("畸形 JSON / 空条件按不满足处理")
    void malformedConfigIsFalse() {
        DelegateExecution execution = execution(Map.of());
        assertFalse(flowUtils.evaluateCondition(execution, ""));
        assertFalse(flowUtils.evaluateCondition(execution, "not-a-json"));
        assertFalse(flowUtils.evaluateCondition(execution, "{\"kind\":\"rule\"}"));
    }

    // ------------------------------------------------------------------

    /**
     * 设计器保存的根节点永远是条件组，单条条件会被包一层 all 分组再提交
     */
    private boolean evaluate(ConditionNode config, Map<String, Object> variables) {
        ConditionNode root = config.isGroup() ? config : group("all", config);
        try {
            return flowUtils.evaluateCondition(execution(variables),
                    objectMapper.writeValueAsString(root));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static ConditionNode group(String logic, ConditionNode... children) {
        ConditionNode group = new ConditionNode();
        group.setKind(ConditionNode.KIND_GROUP);
        group.setLogic(logic);
        group.setChildren(List.of(children));
        return group;
    }

    private static ConditionNode rule(String variable, String valueType, String operator, String value) {
        ConditionNode rule = new ConditionNode();
        rule.setKind(ConditionNode.KIND_RULE);
        rule.setVariable(variable);
        rule.setValueType(valueType);
        rule.setOperator(operator);
        rule.setValue(value);
        return rule;
    }

    private static DelegateExecution execution(Map<String, Object> variables) {
        Map<String, Object> values = new HashMap<>(variables);
        return (DelegateExecution) Proxy.newProxyInstance(
                DelegateExecution.class.getClassLoader(),
                new Class<?>[]{DelegateExecution.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getVariables" -> values;
                    case "getTenantId" -> "1";
                    case "getVariable" -> values.get((String) args[0]);
                    case "hasVariable" -> values.containsKey((String) args[0]);
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "DelegateExecutionMock";
                    default -> null;
                });
    }
}
