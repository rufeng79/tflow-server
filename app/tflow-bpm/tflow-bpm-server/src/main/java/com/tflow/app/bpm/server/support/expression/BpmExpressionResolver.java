package com.tflow.app.bpm.server.support.expression;

import com.tflow.app.bpm.server.dto.ConditionNode;
import com.tflow.app.bpm.server.utils.FlowUtils;
import com.tflow.web.exception.BizException;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.delegate.JavaDelegate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 前端表达式的解析与生成 —— 全项目唯一知道「BPMN 里的表达式长什么样」的地方。
 *
 * <p>前端只写字符串字面量：
 * <pre>
 * ${'{"expressionType":"sequenceFlowCondition","params":{...}}'}
 * </pre>
 * <p>不带 {@code ${...}} 的普通字面量（固定处理人 id / 姓名）原样返回；
 * 任何手写的 {@code ${...}} 都视为非法表达式，不再交给 JUEL 执行。
 * 引擎解析表达式时（{@link BpmExpressionManager#createExpression}）调 {@link #toExecutable}，
 * 这里按 {@code expressionType} 生成真正的调用，再交给 Flowable 的 JUEL 解析：
 * <pre>
 * 流转条件  ${flowUtils.evaluateCondition(execution, '{...}')}
 * 服务任务  ${helloService}
 * </pre>
 *
 * <p>JSON 里的内容只会被当成<strong>数据</strong>：拼进去之前按 UEL 单引号字符串规则转义，
 * 值里写 {@code ${...}} 也只是一段普通文本，不存在二次求值。
 *
 * <p>同时负责给出「表达式里能看见哪些 bean」的白名单（{@link #registeredBeans()}），
 * 引擎默认会把整个 Spring 容器都暴露给 UEL（{@code SpringBeanFactoryProxyMap}），
 * 那样 {@code ${someBean.someMethod()}} 就能调到任意服务 —— 这里收窄成只有：
 * {@code flowUtils}、所有 {@link JavaDelegate} 业务 bean、以及配置里显式列出的 bean。
 */
@Slf4j
@Component
public class BpmExpressionResolver {

    /** 表达式形态：整个表达式就是一个字符串字面量 */
    private static final Pattern LITERAL_JSON = Pattern.compile(
            "^\\$\\{\\s*'((?:[^'\\\\]|\\\\.)*)'\\s*}$", Pattern.DOTALL);

    /** 表达式里始终可用的工具 bean（FlowUtils 的 bean 名） */
    public static final String FLOW_UTILS_BEAN = "flowUtils";

    /** 单个表达式 JSON 的最大长度，防畸形配置 */
    private static final int MAX_EXPRESSION_LENGTH = 20000;

    /** 原始表达式 → 生成结果的缓存上限（数量 = 部署过的条件表达式条数，天然有界） */
    private static final int MAX_CACHE_ENTRIES = 2000;

    private final Map<String, String> convertCache = new ConcurrentHashMap<>();

    private final ObjectMapper objectMapper;

    private final ApplicationContext applicationContext;

    private final FlowUtils flowUtils;

    /**
     * 除 {@link JavaDelegate} 之外，额外允许在表达式里引用的 bean 名（逗号分隔）
     */
    @Value("${bpm.expression.beans:}")
    private String extraBeanNames = "";

    public BpmExpressionResolver(ObjectMapper objectMapper,
                                 ApplicationContext applicationContext,
                                 FlowUtils flowUtils) {
        this.objectMapper = objectMapper;
        this.applicationContext = applicationContext;
        this.flowUtils = flowUtils;
    }

    // ------------------------------------------------------------------
    // JSON → 可执行表达式（引擎解析时调用）
    // ------------------------------------------------------------------

    /**
     * 把前端写的表达式翻译成 Flowable 能执行的表达式。
     *
     * <p>只有两类输入能到这里：普通字面量（不带 {@code ${...}}，原样返回）
     * 和设计器写的字符串字面量 {@code ${'...JSON...'}}（按 {@code expressionType} 生成调用）。
     * 任何手写的 {@code ${...}} 都是非法表达式，直接拒绝，不再交给 JUEL 解析。
     */
    public String toExecutable(String expression) {
        if (expression == null) {
            return null;
        }
        // 普通字面量不是表达式（例如固定的处理人 id / 姓名），原样返回
        if (!expression.contains("${")) {
            return expression;
        }
        // 条件求值每走一次连线就会调到这里，缓存「原始表达式 → 生成结果」避免重复解析 JSON
        String cached = convertCache.get(expression);
        if (cached != null) {
            return cached;
        }

        String json = literalJson(expression);
        if (json == null) {
            throw new BizException("BPM-400", "表达式不是设计器支持的格式：" + abbreviate(expression));
        }

        ExpressionEnvelope envelope = envelopeOf(readTree(json, "表达式"), "表达式");
        BpmExpressionType type = BpmExpressionType.of(envelope.getExpressionType());
        JsonNode params = envelope.getParams();
        type.checkParams(params, "表达式");

        String executable = type.build(params);
        if (convertCache.size() < MAX_CACHE_ENTRIES) {
            convertCache.put(expression, executable);
        }
        log.debug("表达式转换: type={} -> {}", envelope.getExpressionType(), abbreviate(executable));
        return executable;
    }

    // ------------------------------------------------------------------
    // 保存版本时的校验（只解析，不生成）
    // ------------------------------------------------------------------

    /**
     * 解析连线上的流转条件：{@code ${'{"expressionType":"sequenceFlowCondition","params":{...}}'}}
     *
     * @param where 出错时的定位信息，例如「连线「审批通过」」
     */
    public ConditionNode readCondition(String expression, String where) {
        String json = literalJson(expression);
        if (json == null) {
            throw new BizException("BPM-400", where + "的流转条件不是设计器支持的格式");
        }

        ExpressionEnvelope envelope = envelopeOf(readTree(json, where), where);
        if (!BpmExpressionType.SEQUENCE_FLOW_CONDITION.getCode().equals(envelope.getExpressionType())) {
            throw new BizException("BPM-400",
                    where + "的表达式类型 " + envelope.getExpressionType() + " 不能用作流转条件");
        }

        try {
            return objectMapper.treeToValue(envelope.getParams(), ConditionNode.class);
        } catch (Exception e) {
            throw new BizException("BPM-400", where + "的流转条件结构不合法：" + e.getMessage());
        }
    }

    /**
     * 校验服务任务的实现配置：{@code ${'{"expressionType":"serviceTask:xxx","params":{...}}'}}
     *
     * <p>服务任务不允许直接写实现类或表达式，只能从设计器提供的服务里选；
     * 这里确认类型属于服务任务、参数是设计器声明过的那几个，并保证对应的 bean 真的存在。
     *
     * @param where 出错时的定位信息，例如「服务任务「发送通知」」
     */
    public void checkServiceTask(String expression, String where) {
        String json = literalJson(expression);
        if (json == null) {
            throw new BizException("BPM-400", where + "的服务配置不是设计器支持的格式");
        }

        ExpressionEnvelope envelope = envelopeOf(readTree(json, where), where);
        BpmExpressionType type = BpmExpressionType.of(envelope.getExpressionType());
        if (type.getCategory() != BpmExpressionType.Category.SERVICE_TASK) {
            throw new BizException("BPM-400",
                    where + "的表达式类型 " + type.getCode() + " 不能用作服务实现");
        }

        JsonNode params = envelope.getParams();
        type.checkParams(params, where);

        // 生成的表达式必须是白名单里的 JavaDelegate，否则部署了也跑不起来
        String bean = type.beanName();
        if (!applicationContext.containsBean(bean)
                || !applicationContext.isTypeMatch(bean, JavaDelegate.class)) {
            throw new BizException("BPM-400", where + "对应的服务 " + bean + " 不存在或不是 JavaDelegate");
        }
    }

    /**
     * 校验用户任务 / 多实例上的一段值：普通字面量放过，带 {@code ${...}} 时只认设计器信封。
     *
     * @param allowed 允许出现在这里的表达式分类，防止把流转条件的信封塞到处理人上
     */
    public void checkExpression(String expression, String where,
                                BpmExpressionType.Category... allowed) {
        if (expression == null || expression.isBlank()) {
            return;
        }
        if (!expression.contains("${")) {
            if (expression.contains("$")) {
                throw new BizException("BPM-400", where + "包含非法字符 $");
            }
            return;
        }

        String json = literalJson(expression);
        if (json == null) {
            throw new BizException("BPM-400", where + "的表达式不是设计器支持的格式");
        }

        ExpressionEnvelope envelope = envelopeOf(readTree(json, where), where);
        BpmExpressionType type = BpmExpressionType.of(envelope.getExpressionType());
        if (!Arrays.asList(allowed).contains(type.getCategory())) {
            throw new BizException("BPM-400",
                    where + "的表达式类型 " + type.getCode() + " 不能用于此处");
        }
        type.checkParams(envelope.getParams(), where);
    }

    // ------------------------------------------------------------------
    // 表达式里可见的 bean
    // ------------------------------------------------------------------

    /**
     * 注册到 ExpressionManager 的 bean 白名单。
     *
     * <p>返回的 Map 是按名字<strong>懒解析</strong>的：只有 {@code flowUtils}、
     * {@link JavaDelegate} 业务 bean 与配置里列出的 bean 能被取到，其余名字一律 {@code null}，
     * 因此 UEL 里写不出 {@code ${runtimeService...}} 这类调用。
     *
     * <p>用懒解析而不是启动时把 bean 全捞出来，是为了避免在引擎初始化阶段提前实例化
     * 那些依赖 {@code RuntimeService} 的委派 bean（会形成循环依赖）。
     */
    public Map<Object, Object> registeredBeans() {
        return new ExpressionBeanMap(applicationContext, flowUtils, extraBeanNameSet());
    }

    private Set<String> extraBeanNameSet() {
        if (extraBeanNames == null || extraBeanNames.isBlank()) {
            return Set.of();
        }
        Set<String> names = new LinkedHashSet<>();
        Arrays.stream(extraBeanNames.split(","))
                .map(String::trim)
                .filter(name -> !name.isEmpty())
                .forEach(names::add);
        return Collections.unmodifiableSet(names);
    }

    /**
     * 允许在表达式里引用的 bean：固定工具 bean + {@link JavaDelegate} + 配置里列出的
     */
    static final class ExpressionBeanMap extends java.util.AbstractMap<Object, Object> {

        private final ApplicationContext applicationContext;

        private final FlowUtils flowUtils;

        private final Set<String> extraBeanNames;

        ExpressionBeanMap(ApplicationContext applicationContext,
                          FlowUtils flowUtils,
                          Set<String> extraBeanNames) {
            this.applicationContext = applicationContext;
            this.flowUtils = flowUtils;
            this.extraBeanNames = extraBeanNames;
        }

        @Override
        public Object get(Object key) {
            if (!(key instanceof String name) || name.isBlank()) {
                return null;
            }
            if (FLOW_UTILS_BEAN.equals(name)) {
                return flowUtils;
            }
            // containsBean 对不存在的名字返回 false；isTypeMatch 在缺定义时会抛异常
            if (!applicationContext.containsBean(name)) {
                return null;
            }
            if (extraBeanNames.contains(name)) {
                return applicationContext.getBean(name);
            }
            // 服务任务的 delegateExpression="${xxx}" 依赖这里解析
            return applicationContext.isTypeMatch(name, JavaDelegate.class)
                    ? applicationContext.getBean(name)
                    : null;
        }

        @Override
        public boolean containsKey(Object key) {
            return get(key) != null;
        }

        /**
         * 不提供遍历 —— 白名单是「按名字可解析」，不是「把所有 bean 列出来」
         */
        @Override
        public Set<Entry<Object, Object>> entrySet() {
            return Set.of();
        }
    }

    // ------------------------------------------------------------------
    // 小工具
    // ------------------------------------------------------------------

    /**
     * 取出 {@code ${'...'}} 里的 JSON，不是这个形态返回 {@code null}
     */
    String literalJson(String expression) {
        return matchAndUnescape(LITERAL_JSON, expression, "表达式");
    }

    private String matchAndUnescape(Pattern pattern, String expression, String where) {
        if (expression == null) {
            return null;
        }
        if (expression.length() > MAX_EXPRESSION_LENGTH) {
            throw new BizException("BPM-400", where + "内容过长");
        }
        Matcher matcher = pattern.matcher(expression.trim());
        if (!matcher.matches()) {
            return null;
        }
        return unescapeUel(matcher.group(1));
    }

    private JsonNode readTree(String json, String where) {
        try {
            return objectMapper.readTree(json);
        } catch (Exception e) {
            throw new BizException("BPM-400", where + "不是合法 JSON：" + e.getMessage());
        }
    }

    /**
     * 解析表达式信封；缺少 {@code expressionType} 直接拒绝
     */
    private ExpressionEnvelope envelopeOf(JsonNode root, String where) {
        if (textOf(root, "expressionType") == null) {
            throw new BizException("BPM-400", where + "缺少 expressionType");
        }
        try {
            ExpressionEnvelope envelope = objectMapper.treeToValue(root, ExpressionEnvelope.class);
            if (envelope.getParams() == null || envelope.getParams().isNull()) {
                throw new BizException("BPM-400", where + "缺少 params");
            }
            return envelope;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("BPM-400", where + "结构不合法：" + e.getMessage());
        }
    }

    private static String textOf(JsonNode root, String field) {
        JsonNode node = root.get(field);
        return node == null || !node.isString() || node.asString().isBlank() ? null : node.asString();
    }

    /**
     * UEL 单引号字符串反转义：{@code \\} → {@code \}、{@code \'} → {@code '}
     */
    private static String unescapeUel(String value) {
        StringBuilder result = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (current == '\\' && i + 1 < value.length()) {
                result.append(value.charAt(++i));
            } else {
                result.append(current);
            }
        }
        return result.toString();
    }

    private static String abbreviate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 120 ? value : value.substring(0, 120) + "...";
    }
}
