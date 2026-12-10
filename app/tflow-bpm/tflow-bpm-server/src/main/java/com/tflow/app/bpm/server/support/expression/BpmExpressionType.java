package com.tflow.app.bpm.server.support.expression;

import com.tflow.web.exception.BizException;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 前端表达式类型 → 具体 Flowable 表达式的映射。
 *
 * <p>设计器不往 BPMN 里写可执行 UEL，只写一个字符串字面量：
 * <pre>
 * ${'{"expressionType":"sequenceFlowCondition","params":{...}}'}
 * </pre>
 * 引擎解析表达式时由 {@link BpmExpressionResolver} 读出 JSON，按 {@code expressionType}
 * 在这里找到对应的落地方式，生成真正的表达式再交给 Flowable：
 * <pre>
 * 流转条件  ${flowUtils.evaluateCondition(execution, '{...}')}
 * 直接主管  ${flowUtils.director(applyUserId)}
 * 会签集合  ${flowUtils.strToList('1,2,3')}
 * 服务任务  ${helloService}   （delegateExpression：引擎解析出 JavaDelegate 后调 execute）
 * </pre>
 *
 * <p>新增一种表达式 = 加一个枚举常量，实现 {@link #body} 并按需声明
 * {@link #allowedParams()}：参数怎么拼、要不要转义，都在这里集中决定，
 * JSON 里的值永远只当字面量。
 */
public enum BpmExpressionType {

    /**
     * 流转条件：params 是条件树 JSON，交给 {@code flowUtils.evaluateCondition(execution, json)}
     */
    SEQUENCE_FLOW_CONDITION(Category.FLOW_CONDITION, "sequenceFlowCondition", "flowUtils") {
        @Override
        protected String body(JsonNode params) {
            return beanName() + ".evaluateCondition(execution, '" + escapeUel(params.toString()) + "')";
        }

        /**
         * 条件树的结构由 {@link BpmExpressionResolver#readCondition} 解析成
         * {@code ConditionNode} 后逐项校验，这里不按字段名拦
         */
        @Override
        protected void checkParams(JsonNode params, String where) {
            requireObject(params, where);
            // 结构校验见 BpmnSecurityValidator#checkConditionGroup
        }
    },

    /**
     * 流程变量：会签时每个实例的处理人取多实例变量，如 {@code ${approver}}
     */
    VARIABLE(Category.USER_TASK, "variable", null) {
        @Override
        protected String body(JsonNode params) {
            return params.get("name").asString();
        }

        @Override
        protected Set<String> allowedParams() {
            return Set.of("name");
        }

        @Override
        protected void checkParams(JsonNode params, String where) {
            super.checkParams(params, where);
            requireIdentifier(params.get("name"), "name", where);
        }
    },

    /**
     * 直接主管：params.variable 指定发起人 id 变量名，生成 {@code ${flowUtils.director(applyUserId)}}
     */
    DIRECTOR(Category.USER_TASK, "director", "flowUtils") {
        @Override
        protected String body(JsonNode params) {
            return beanName() + ".director(" + params.get("variable").asString() + ")";
        }

        @Override
        protected Set<String> allowedParams() {
            return Set.of("variable");
        }

        @Override
        protected void checkParams(JsonNode params, String where) {
            super.checkParams(params, where);
            requireIdentifier(params.get("variable"), "variable", where);
        }
    },

    /**
     * 会签参与人集合：params.value 只是逗号分隔的编码数据，生成 {@code ${flowUtils.strToList('...')}}
     */
    STR_TO_LIST(Category.MULTI_INSTANCE_COLLECTION, "strToList", "flowUtils") {
        @Override
        protected String body(JsonNode params) {
            return beanName() + ".strToList('" + escapeUel(params.get("value").asString()) + "')";
        }

        @Override
        protected Set<String> allowedParams() {
            return Set.of("value");
        }

        @Override
        protected void checkParams(JsonNode params, String where) {
            super.checkParams(params, where);
            JsonNode value = params.get("value");
            if (value == null || !value.isString() || value.asString().isBlank()
                    || value.asString().length() > 4000) {
                throw new BizException("BPM-400", where + "的会签参与人编码不合法");
            }
        }
    },

    /**
     * 会签完成条件：params.percentage 是 1~100 的通过比例，生成比例表达式
     */
    COMPLETION_CONDITION(Category.MULTI_INSTANCE_COMPLETION, "completionCondition", null) {
        @Override
        protected String body(JsonNode params) {
            BigDecimal ratio = BigDecimal.valueOf(params.get("percentage").asInt())
                    .divide(BigDecimal.valueOf(100));
            return "nrOfCompletedInstances/nrOfInstances >= " + ratio.stripTrailingZeros().toPlainString();
        }

        @Override
        protected Set<String> allowedParams() {
            return Set.of("percentage");
        }

        @Override
        protected void checkParams(JsonNode params, String where) {
            super.checkParams(params, where);
            JsonNode percentage = params.get("percentage");
            if (percentage == null || !percentage.isNumber()) {
                throw new BizException("BPM-400", where + "的会签通过比例必须是数字");
            }
            double value = percentage.asDouble();
            if (value < 1 || value > 100 || Math.floor(value) != value) {
                throw new BizException("BPM-400", where + "的会签通过比例必须是 1~100 的整数");
            }
        }
    },

    /**
     * 服务任务：Hello World —— 对应 {@code helloService.execute(execution)}
     */
    SERVICE_TASK_HELLO_WORLD(Category.SERVICE_TASK, "serviceTask:helloWorld", "helloService") {
        @Override
        protected String body(JsonNode params) {
            // 写在 delegateExpression 上：引擎要的是 JavaDelegate 本身，由它去调 execute
            return beanName();
        }
    };

    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");

    /**
     * 表达式用在哪 —— 决定它能出现在 BPMN 的什么位置
     */
    public enum Category {
        /** 连线的 conditionExpression：求值结果必须是布尔 */
        FLOW_CONDITION,
        /** 用户任务的 assignee / candidateUsers / candidateGroups */
        USER_TASK,
        /** 多实例的 collection：求值结果必须是集合 */
        MULTI_INSTANCE_COLLECTION,
        /** 多实例的 completionCondition：求值结果必须是布尔 */
        MULTI_INSTANCE_COMPLETION,
        /** 服务任务的 delegateExpression：求值结果必须是 JavaDelegate */
        SERVICE_TASK
    }

    private final Category category;

    private final String code;

    /** 生成的表达式里引用的 bean 名；不引用 bean 的类型为 null */
    private final String beanName;

    BpmExpressionType(Category category, String code, String beanName) {
        this.category = category;
        this.code = code;
        this.beanName = beanName;
    }

    public Category getCategory() {
        return category;
    }

    public String getCode() {
        return code;
    }

    /**
     * 生成的表达式里引用的 bean 名 —— 必须在 {@link BpmExpressionResolver#registeredBeans()} 白名单内
     */
    public String beanName() {
        return beanName;
    }

    /**
     * 表达式本体（不含外层 {@code ${...}}）
     *
     * @param params {@code params} 节点
     */
    protected abstract String body(JsonNode params);

    /**
     * 允许出现在 {@code params} 里的字段名：设计器没配过的键一律拒绝，防止悄悄塞配置
     */
    protected Set<String> allowedParams() {
        return Set.of();
    }

    /**
     * 参数校验：默认要求「params 是对象 + 没有多余字段」，值类型按需在子类里补
     */
    protected void checkParams(JsonNode params, String where) {
        requireObject(params, where);
        for (String name : params.propertyNames()) {
            if (!allowedParams().contains(name)) {
                throw new BizException("BPM-400", where + "不支持参数 " + name);
            }
        }
    }

    /**
     * 生成给 Flowable 执行的表达式
     */
    public String build(JsonNode params) {
        return "${" + body(params) + "}";
    }

    /**
     * 按前端传的 {@code expressionType} 找类型，未知类型直接拒绝
     */
    public static BpmExpressionType of(String code) {
        for (BpmExpressionType type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        throw new BizException("BPM-400", "不支持的表达式类型：" + code);
    }

    protected static void requireObject(JsonNode params, String where) {
        if (params == null || !params.isObject()) {
            throw new BizException("BPM-400", where + "的参数必须是对象");
        }
    }

    private static void requireIdentifier(JsonNode value, String field, String where) {
        if (value == null || !value.isString() || !IDENTIFIER.matcher(value.asString()).matches()) {
            throw new BizException("BPM-400", where + "的 " + field + " 必须是合法变量名");
        }
    }

    /**
     * UEL 单引号字符串转义：{@code \} → {@code \\}、{@code '} → {@code \'}
     */
    static String escapeUel(String value) {
        return value.replace("\\", "\\\\").replace("'", "\\'");
    }
}
