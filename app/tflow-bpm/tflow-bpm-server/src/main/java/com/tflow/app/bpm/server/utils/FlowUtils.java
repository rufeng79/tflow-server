package com.tflow.app.bpm.server.utils;

import com.tflow.app.bpm.server.dto.ConditionNode;
import com.tflow.app.sys.api.dto.UserCodes;
import com.tflow.app.sys.api.dto.UserInfo;
import com.tflow.app.sys.api.feign.UserFeignClient;
import org.flowable.engine.delegate.DelegateExecution;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 流程表达式里可用的工具方法（BPMN 中以 {@code flowUtils} 引用）。
 *
 * <p>流转条件由设计器写成 {@code ${'{"expressionType":"sequenceFlowCondition","params":{...}}'}}，
 * 引擎解析时由 {@code BpmExpressionManager} 读 JSON、按类型生成
 * {@code ${flowUtils.evaluateCondition(execution, '{...}')}} 再调用本类。
 * 条件树的 JSON 结构见前端 {@code conditionModel.serializeCondition}：
 * <pre>
 * { "kind": "group", "logic": "all|any", "children": [
 *     { "kind": "rule", "variable": "start_amount", "source": "form",
 *       "valueType": "number", "operator": "ge", "value": "20000" },
 *     { "kind": "group", ... }
 * ]}
 * </pre>
 *
 * <p><b>求值全程不碰表达式引擎</b>：JSON 解析成 {@link ConditionNode} 之后，
 * 变量值直接从 {@code execution.getVariables()} 取出来当普通 Java 对象比较 ——
 * 数字走 {@link BigDecimal}、布尔 / 文本走字符串、人员维度走 Feign 查询。
 * 表单里填的 {@code ${...}} 永远只是「一段字符串」，不存在被当成表达式执行的路径。
 *
 * <p>变量缺失（或为空）时条件一律按<strong>不满足</strong>处理 —— 不让没填的表单
 * 意外满足「不等于 / 不包含」把流程带偏。
 */
@Component
public class FlowUtils {

    private static final Logger log = LoggerFactory.getLogger(FlowUtils.class);

    /**
     * user 字段的四种「操作」实际是按哪个维度取用户数据
     */
    private static final Set<String> USER_DIMENSIONS = Set.of("dept", "position", "level", "post");

    @Autowired
    private UserFeignClient userFeignClient;

    @Autowired
    private ObjectMapper objectMapper;

    public List<String> strToList(String value) {
        return Arrays.stream(value.split(",")).toList();
    }

    public String director(Long userId) {
        UserInfo userInfo = userFeignClient.getById(userId);
        Long leaderUserId = userInfo.getLeaderUserId();
        if (leaderUserId == null) {
            return null;
        }

        return userFeignClient.getById(leaderUserId).getUsername();
    }

    /**
     * 求值设计器配置的流转条件。
     *
     * @param execution     当前执行实例，用来取流程变量
     * @param conditionJson 设计器保存的条件 JSON
     * @return 条件满足返回 {@code true}；配置为空 / 无法解析 / 求值异常一律 {@code false}
     */
    public boolean evaluateCondition(DelegateExecution execution, String conditionJson) {
        if (conditionJson == null || conditionJson.isBlank()) {
            return false;
        }

        try {
            ConditionNode config = objectMapper.readValue(conditionJson, ConditionNode.class);
            if (config == null || !config.isGroup()) {
                log.warn("流转条件不是条件组，按不满足处理: {}", conditionJson);
                return false;
            }
            return evaluateGroup(config, execution.getVariables(), execution);
        } catch (Exception e) {
            log.warn("流转条件求值失败，按不满足处理: {}", conditionJson, e);
            return false;
        }
    }

    // ------------------------------------------------------------------
    // 条件树求值（纯 Java，不生成 / 不执行任何表达式）
    // ------------------------------------------------------------------

    /**
     * 一组条件：{@code all} 全满足、{@code any} 任一满足；空组按不满足处理
     */
    private boolean evaluateGroup(ConditionNode group,
                                  Map<String, Object> variables,
                                  DelegateExecution execution) {
        List<ConditionNode> children = group.getChildren();
        if (children == null || children.isEmpty()) {
            return false;
        }

        boolean any = "any".equals(group.getLogic());
        boolean evaluated = false;
        for (ConditionNode child : children) {
            if (child == null) {
                continue;
            }
            evaluated = true;
            boolean matched = child.isGroup()
                    ? evaluateGroup(child, variables, execution)
                    : evaluateRule(child, variables, execution);
            if (any && matched) {
                return true;
            }
            if (!any && !matched) {
                return false;
            }
        }
        return evaluated && !any;
    }

    /**
     * 单条条件：按 {@code valueType} 分派到对应的类型比较
     */
    private boolean evaluateRule(ConditionNode rule,
                                 Map<String, Object> variables,
                                 DelegateExecution execution) {
        String variable = rule.getVariable();
        if (variable == null || variable.isBlank()) {
            return false;
        }
        String operator = defaultIfBlank(rule.getOperator(), "eq");
        String valueType = defaultIfBlank(rule.getValueType(), "string");
        String rawValue = rule.getValue();
        if (rawValue == null || rawValue.isBlank()) {
            return false;
        }

        // user 字段的「部门 / 职务 / 职级 / 岗位」要先查这个人的组织信息，结论在 Java 里算好
        if (USER_DIMENSIONS.contains(operator)) {
            return matchUserDimension(execution, variables, variable, operator, rawValue);
        }

        List<String> values = splitValues(rawValue);
        if (values.isEmpty()) {
            return false;
        }
        Object actual = variables.get(variable);

        if ("number".equals(valueType)) {
            return compareNumber(actual, operator, values);
        }
        if ("boolean".equals(valueType)) {
            return compareBoolean(actual, operator, values.get(0));
        }
        return compareText(actual, operator, values);
    }

    /**
     * 数值比较：两边都归一成 {@link BigDecimal} 再 compareTo，避免 Integer / String 混比
     */
    private boolean compareNumber(Object actual, String operator, List<String> values) {
        BigDecimal left = toNumber(actual);
        if (left == null) {
            return false;
        }

        // 配置里填了非数字，这一行视为无效（与旧实现一致）
        List<BigDecimal> rights = new ArrayList<>(values.size());
        for (String value : values) {
            BigDecimal number = toNumber(value);
            if (number == null) {
                return false;
            }
            rights.add(number);
        }

        if ("in".equals(operator)) {
            return rights.stream().anyMatch(right -> left.compareTo(right) == 0);
        }
        if ("nin".equals(operator)) {
            return rights.stream().noneMatch(right -> left.compareTo(right) == 0);
        }

        int compared = left.compareTo(rights.get(0));
        return switch (operator) {
            case "eq" -> compared == 0;
            case "ne" -> compared != 0;
            case "gt" -> compared > 0;
            case "ge" -> compared >= 0;
            case "lt" -> compared < 0;
            case "le" -> compared <= 0;
            default -> false;
        };
    }

    /**
     * 布尔比较：按文本比较（值可能是 true/false，也可能是 1/是）
     */
    private boolean compareBoolean(Object actual, String operator, String value) {
        String left = toText(actual);
        if (left == null) {
            return false;
        }
        boolean expected = "true".equalsIgnoreCase(value) || "1".equals(value) || "是".equals(value);
        String target = String.valueOf(expected);
        return switch (operator) {
            case "eq" -> left.equalsIgnoreCase(target);
            case "ne" -> !left.equalsIgnoreCase(target);
            default -> false;
        };
    }

    /**
     * 文本比较：等于 / 不等于 / 包含 / 不包含 / 属于 / 不属于 / 字典序
     */
    private boolean compareText(Object actual, String operator, List<String> values) {
        String left = toText(actual);
        String first = values.get(0);
        return switch (operator) {
            case "eq" -> first.equals(left);
            case "ne" -> left != null && !first.equals(left);
            case "contains" -> left != null && left.contains(first);
            case "notcontains" -> left != null && !left.contains(first);
            case "in" -> values.stream().anyMatch(value -> value.equals(left));
            case "nin" -> left != null && values.stream().noneMatch(value -> value.equals(left));
            // 文本类型的比较，设计器只给到 eq/ne/contains/in，这里兜底按字典序
            case "gt" -> left != null && left.compareTo(first) > 0;
            case "ge" -> left != null && left.compareTo(first) >= 0;
            case "lt" -> left != null && left.compareTo(first) < 0;
            case "le" -> left != null && left.compareTo(first) <= 0;
            default -> false;
        };
    }

    // ------------------------------------------------------------------
    // user 字段：部门 / 职务 / 职级 / 岗位
    // ------------------------------------------------------------------

    /**
     * 变量里存的是用户 id（人员选择组件），按维度取这个人的组织信息，
     * 与配置里选的 id 集合求交集。
     */
    private boolean matchUserDimension(DelegateExecution execution,
                                       Map<String, Object> variables,
                                       String variable,
                                       String dimension,
                                       String rawValue) {
        Set<String> selected = new HashSet<>(splitValues(rawValue));
        if (selected.isEmpty()) {
            return false;
        }
        Long userId = firstId(variables.get(variable));
        if (userId == null) {
            return false;
        }
        return userDimensionIds(execution, userId, dimension).stream().anyMatch(selected::contains);
    }

    private Set<String> userDimensionIds(DelegateExecution execution, Long userId, String dimension) {
        try {
            if ("post".equals(dimension)) {
                UserInfo user = userFeignClient.getById(userId);
                if (user == null || user.getPostIds() == null) {
                    return Set.of();
                }
                return user.getPostIds().stream()
                        .filter(Objects::nonNull)
                        .map(String::valueOf)
                        .collect(java.util.stream.Collectors.toSet());
            }

            if ("dept".equals(dimension)) {
                UserInfo user = userFeignClient.getById(userId);
                if (user == null || user.getDeptId() == null) {
                    return Set.of();
                }
                // 只认用户所属的那个部门：公司 / 子公司 / 顶级部门都不算匹配
                return Set.of(String.valueOf(user.getDeptId()));
            }

            // 职务 / 职级取当前登录岗位那一份 —— token 里是单值（position_id / position_level）
            Long tenantId = tenantIdOf(execution);
            if (tenantId == null) {
                return Set.of();
            }
            UserCodes codes = userFeignClient.getCodesById(tenantId, userId);
            if (codes == null) {
                return Set.of();
            }
            if ("position".equals(dimension)) {
                return codes.getPositionId() == null
                        ? Set.of()
                        : Set.of(String.valueOf(codes.getPositionId()));
            }
            return codes.getPositionLevel() == null
                    ? Set.of()
                    : Set.of(String.valueOf(codes.getPositionLevel()));
        } catch (RuntimeException e) {
            log.warn("流转条件解析用户组织信息失败: userId={}, dimension={}", userId, dimension, e);
            return Set.of();
        }
    }

    private Long tenantIdOf(DelegateExecution execution) {
        String tenantId = execution.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(tenantId);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // 类型归一 / 小工具
    // ------------------------------------------------------------------

    /**
     * 任意值 → BigDecimal，转不了返回 null
     */
    public static BigDecimal toNumber(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        if (value instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 任意值 → 字符串。集合按逗号拼接，这样多选字段也能用「包含」判断。
     */
    public static String toText(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Collection<?> collection) {
            return collection.stream()
                    .filter(Objects::nonNull)
                    .map(String::valueOf)
                    .collect(java.util.stream.Collectors.joining(","));
        }
        return String.valueOf(value);
    }

    private static String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static List<String> splitValues(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split("[,，\\n]"))
                .map(String::trim)
                .filter(item -> !item.isEmpty())
                .toList();
    }

    /**
     * 变量里的用户 id：可能是数字、字符串，也可能是集合
     */
    private static Long firstId(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Collection<?> collection) {
            return collection.stream()
                    .map(FlowUtils::firstId)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(null);
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        for (String item : splitValues(String.valueOf(value))) {
            try {
                return Long.valueOf(item);
            } catch (NumberFormatException ignored) {
                // 不是 id，看下一个
            }
        }
        return null;
    }
}
