package com.tflow.app.bpm.server.support;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 流程变量前缀规则。
 *
 * <p>Flowable 的变量是「一个实例一个作用域」，多个审批节点出现同名字段
 * （比如每个节点都有 {@code director_advice}）时会互相覆盖。约定按来源加前缀：
 *
 * <ul>
 *   <li>发起表单变量 —— {@code start_} 前缀：{@code amount} → {@code start_amount}</li>
 *   <li>审批表单变量 —— 节点 id 前缀：{@code director_advice} →
 *       {@code Activity_1aiwzsw_director_advice}</li>
 *   <li>审批的 {@code action} / {@code comment} 同样带节点 id 前缀</li>
 * </ul>
 *
 * <p>写：{@link #prefixForStart} / {@link #prefixForActivity}；
 * 读：{@link #startVariables} / {@link #activityVariables} 去前缀后再返回，
 * 前端拿到的仍是原始字段名。
 *
 * <p>BPMN 里的表达式要按加前缀后的名字写，例如
 * {@code ${start_amount > 1000}}、{@code ${Activity_1aiwzsw_action == 'pass'}}。
 */
public final class VariablePrefixes {

    /** 发起节点的变量前缀 */
    public static final String START_PREFIX = "start_";

    /**
     * 不加前缀的系统键
     *
     * <p>{@code applyUserId} 给 BPMN 取发起人用，{@code businessKey/businessType}
     * 是业务回填（{@code bpm_ru_flow_instance} / {@code bpm_ru_task} 的同名列）用的 ——
     * 这几个加了前缀，表达式和回填会一起失效，所以单独放行。
     */
    private static final Set<String> RESERVED = Set.of(
            "applyUserId",
            "businessKey", "business_key", "bizKey",
            "businessType", "business_type", "bizType");

    private VariablePrefixes() {
    }

    /**
     * 节点 id 前缀；节点 id 为空时返回 null（调用方按不加前缀处理）
     */
    public static String activityPrefix(String activityId) {
        return activityId == null || activityId.isBlank() ? null : activityId + "_";
    }

    /**
     * 发起变量加前缀
     */
    public static Map<String, Object> prefixForStart(Map<String, Object> variables) {
        return prefix(variables, START_PREFIX);
    }

    /**
     * 审批变量加节点 id 前缀；节点 id 为空时只做一份拷贝
     */
    public static Map<String, Object> prefixForActivity(Map<String, Object> variables, String activityId) {
        String prefix = activityPrefix(activityId);
        return prefix == null ? copy(variables) : prefix(variables, prefix);
    }

    /**
     * 读发起节点的变量：只取 {@code start_} 前缀的键并去掉前缀
     *
     * <p>实例变量里还混着各审批节点合并进来的变量，这里过滤掉，发起节点只回发起时填的值。
     * 老实例（加前缀之前发起的）一个 {@code start_} 键都没有，原样返回 ——
     * 否则历史数据在详情页会突然变空。
     */
    public static Map<String, Object> startVariables(Map<String, Object> instanceVariables) {
        if (instanceVariables == null || instanceVariables.isEmpty()) {
            return new LinkedHashMap<>();
        }
        Map<String, Object> stripped = strip(instanceVariables, START_PREFIX);
        return stripped.isEmpty() ? new LinkedHashMap<>(instanceVariables) : stripped;
    }

    /**
     * 读审批节点的变量：去掉该节点 id 前缀
     *
     * <p>老数据（没加前缀时落的快照）去完为空，原样返回。
     */
    public static Map<String, Object> activityVariables(Map<String, Object> variables, String activityId) {
        if (variables == null || variables.isEmpty()) {
            return new LinkedHashMap<>();
        }
        String prefix = activityPrefix(activityId);
        if (prefix == null) {
            return new LinkedHashMap<>(variables);
        }
        Map<String, Object> stripped = strip(variables, prefix);
        return stripped.isEmpty() ? new LinkedHashMap<>(variables) : stripped;
    }

    // ==================== 内部工具 ====================

    private static Map<String, Object> prefix(Map<String, Object> variables, String prefix) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (variables == null) {
            return result;
        }
        variables.forEach((key, value) -> {
            if (key == null) {
                return;
            }
            result.put(RESERVED.contains(key) ? key : prefix + key, value);
        });
        return result;
    }

    private static Map<String, Object> strip(Map<String, Object> variables, String prefix) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (variables == null || prefix == null) {
            return result;
        }
        variables.forEach((key, value) -> {
            if (key != null && key.startsWith(prefix) && key.length() > prefix.length()) {
                result.put(key.substring(prefix.length()), value);
            }
        });
        return result;
    }

    private static Map<String, Object> copy(Map<String, Object> variables) {
        return variables == null ? new LinkedHashMap<>() : new LinkedHashMap<>(variables);
    }
}
