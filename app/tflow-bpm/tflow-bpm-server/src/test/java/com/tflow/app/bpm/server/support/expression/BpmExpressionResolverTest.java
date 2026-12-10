package com.tflow.app.bpm.server.support.expression;

import com.tflow.app.bpm.server.dto.ConditionNode;
import com.tflow.app.bpm.server.utils.FlowUtils;
import com.tflow.web.exception.BizException;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 表达式解析：JSON 信封 → Flowable 调用，以及表达式内可见 bean 的白名单
 */
class BpmExpressionResolverTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final FlowUtils flowUtils = new FlowUtils();

    private final StaticApplicationContext context = context();

    private final BpmExpressionResolver resolver =
            new BpmExpressionResolver(objectMapper, context, flowUtils);

    private static final String CONDITION_PARAMS = "{\"id\":\"c1\",\"kind\":\"group\",\"logic\":\"all\","
            + "\"children\":[{\"id\":\"r1\",\"kind\":\"rule\",\"fieldKey\":\"system:applyUserId\","
            + "\"variable\":\"applyUserId\",\"source\":\"system\",\"valueType\":\"user\","
            + "\"operator\":\"dept\",\"value\":\"34\",\"valueLabel\":\"行政部\"}]}";

    private static final String ENVELOPE = "{\"expressionType\":\"sequenceFlowCondition\","
            + "\"params\":" + CONDITION_PARAMS + "}";

    // ------------------------------------------------------------------
    // JSON → 可执行表达式
    // ------------------------------------------------------------------

    @Test
    @DisplayName("流转条件信封被翻译成 flowUtils.evaluateCondition(execution, json)")
    void convertsSequenceFlowCondition() {
        String executable = resolver.toExecutable("${'" + escape(ENVELOPE) + "'}");

        String prefix = "${flowUtils.evaluateCondition(execution, '";
        assertTrue(executable.startsWith(prefix), executable);
        assertTrue(executable.endsWith("')}"), executable);

        // 去掉调用外壳后应当还是原来那份 params
        String json = executable.substring(prefix.length(), executable.length() - "')}".length());
        JsonNode params = objectMapper.readTree(unescape(json));
        assertEquals("applyUserId", params.get("children").get(0).get("variable").asString());
        assertEquals("dept", params.get("children").get(0).get("operator").asString());
    }

    @Test
    @DisplayName("params 里的引号 / 反斜杠按 UEL 字符串转义，不会被当成语法")
    void escapesQuotesInParams() {
        String params = "{\"kind\":\"group\",\"logic\":\"all\",\"children\":[{\"kind\":\"rule\","
                + "\"variable\":\"applicant\",\"valueType\":\"string\",\"operator\":\"eq\","
                + "\"value\":\"O'Brien\\\\\"}]}";
        String envelope = "{\"expressionType\":\"sequenceFlowCondition\",\"params\":" + params + "}";

        String executable = resolver.toExecutable("${'" + escape(envelope) + "'}");

        assertTrue(executable.contains("\\'"), executable);
        assertTrue(executable.contains("\\\\"), executable);
    }

    @Test
    @DisplayName("普通字面量原样返回，手写的 UEL 表达式一律拒绝")
    void rejectsRawExpressions() {
        assertEquals("12345", resolver.toExecutable("12345"));
        assertEquals("张三", resolver.toExecutable("张三"));
        assertNull(resolver.toExecutable(null));

        for (String expression : new String[]{
                "${applyUserId}",
                "${flowUtils.director(applyUserId)}",
                "${flowUtils.strToList('1,2,3')}",
                "${nrOfCompletedInstances/nrOfInstances >= 0.5}",
                "前缀${approver}",
                "${'not-json'}"}) {
            assertThrows(BizException.class, () -> resolver.toExecutable(expression), expression);
        }
    }

    @Test
    @DisplayName("新增的几种信封按 type 生成原来的 Flowable 表达式")
    void convertsTypedExpressions() {
        assertEquals("${approver}", convert("variable", "{\"name\":\"approver\"}"));
        assertEquals("${flowUtils.director(applyUserId)}",
                convert("director", "{\"variable\":\"applyUserId\"}"));
        assertEquals("${flowUtils.strToList('1,2,3')}",
                convert("strToList", "{\"value\":\"1,2,3\"}"));
        assertEquals("${nrOfCompletedInstances/nrOfInstances >= 0.5}",
                convert("completionCondition", "{\"percentage\":50}"));
        assertEquals("${nrOfCompletedInstances/nrOfInstances >= 1}",
                convert("completionCondition", "{\"percentage\":100}"));
    }

    @Test
    @DisplayName("信封参数必须合法：变量名不能注入，比例只能是 1~100 的整数")
    void rejectsBadParams() {
        assertThrows(BizException.class,
                () -> convert("director", "{\"variable\":\"x);runtime.exec('calc');//\"}"));
        assertThrows(BizException.class, () -> convert("variable", "{\"name\":\"1bad\"}"));
        assertThrows(BizException.class, () -> convert("completionCondition", "{\"percentage\":0}"));
        assertThrows(BizException.class, () -> convert("completionCondition", "{\"percentage\":50.5}"));
        assertThrows(BizException.class, () -> convert("strToList", "{\"value\":\"\"}"));
        assertThrows(BizException.class, () -> convert("variable", "{\"name\":\"approver\",\"cmd\":\"rm\"}"));
    }

    @Test
    @DisplayName("checkExpression 只接受对应位置的信封类型")
    void checksExpressionByPosition() {
        String director = literal("director", "{\"variable\":\"applyUserId\"}");
        String collection = literal("strToList", "{\"value\":\"1,2,3\"}");
        String completion = literal("completionCondition", "{\"percentage\":100}");
        String variable = literal("variable", "{\"name\":\"approver\"}");

        assertDoesNotThrow(() -> resolver.checkExpression(director, "处理人",
                BpmExpressionType.Category.USER_TASK));
        assertDoesNotThrow(() -> resolver.checkExpression(variable, "处理人",
                BpmExpressionType.Category.USER_TASK));
        assertDoesNotThrow(() -> resolver.checkExpression(collection, "会签集合",
                BpmExpressionType.Category.MULTI_INSTANCE_COLLECTION));
        assertDoesNotThrow(() -> resolver.checkExpression(completion, "会签完成条件",
                BpmExpressionType.Category.MULTI_INSTANCE_COMPLETION));

        // 类别不匹配 / 裸表达式都拒绝
        assertThrows(BizException.class, () -> resolver.checkExpression(collection, "处理人",
                BpmExpressionType.Category.USER_TASK));
        assertThrows(BizException.class, () -> resolver.checkExpression("${approver}", "处理人",
                BpmExpressionType.Category.USER_TASK));
        // 普通字面量放行
        assertDoesNotThrow(() -> resolver.checkExpression("34", "处理人",
                BpmExpressionType.Category.USER_TASK));
    }

    @Test
    @DisplayName("未知 expressionType / 缺 params 直接拒绝")
    void rejectsBadEnvelope() {
        String unknownType = "{\"expressionType\":\"script\",\"params\":{}}";
        assertThrows(BizException.class, () -> resolver.toExecutable("${'" + unknownType + "'}"));

        String noParams = "{\"expressionType\":\"sequenceFlowCondition\"}";
        assertThrows(BizException.class, () -> resolver.toExecutable("${'" + noParams + "'}"));

        assertThrows(BizException.class, () -> resolver.toExecutable("${'not-json'}"));
    }

    @Test
    @DisplayName("服务任务信封被翻译成 delegateExpression 需要的 bean 名")
    void convertsServiceTask() {
        String envelope = "{\"expressionType\":\"serviceTask:helloWorld\",\"params\":{}}";

        // delegateExpression 要的是 JavaDelegate 本身，由引擎去调它的 execute
        assertEquals("${helloService}", resolver.toExecutable("${'" + escape(envelope) + "'}"));
    }

    @Test
    @DisplayName("服务任务配置只认已注册的服务，且不能带未声明的参数")
    void checksServiceTask() {
        String helloWorld = "{\"expressionType\":\"serviceTask:helloWorld\",\"params\":{}}";
        assertDoesNotThrow(() -> resolver.checkServiceTask(
                "${'" + escape(helloWorld) + "'}", "服务任务「svc」"));

        // 未注册的服务类型
        String unknown = "{\"expressionType\":\"serviceTask:formatDisk\",\"params\":{}}";
        assertThrows(BizException.class, () -> resolver.checkServiceTask(
                "${'" + escape(unknown) + "'}", "服务任务「svc」"));

        // 设计器没有声明的参数
        String extraParam = "{\"expressionType\":\"serviceTask:helloWorld\","
                + "\"params\":{\"cmd\":\"rm -rf /\"}}";
        assertThrows(BizException.class, () -> resolver.checkServiceTask(
                "${'" + escape(extraParam) + "'}", "服务任务「svc」"));

        // 流转条件的信封不能当服务实现
        assertThrows(BizException.class, () -> resolver.checkServiceTask(
                "${'" + escape(ENVELOPE) + "'}", "服务任务「svc」"));

        // 手写的实现类 / 方法调用
        assertThrows(BizException.class,
                () -> resolver.checkServiceTask("${helloService}", "服务任务「svc」"));
    }

    // ------------------------------------------------------------------
    // 保存时的解析
    // ------------------------------------------------------------------

    @Test
    @DisplayName("readCondition 从信封里读出条件树")
    void readsEnvelope() {
        ConditionNode condition =
                resolver.readCondition("${'" + escape(ENVELOPE) + "'}", "连线「f1」");
        assertEquals(ConditionNode.KIND_GROUP, condition.getKind());
        assertEquals("applyUserId", condition.getChildren().get(0).getVariable());
    }

    @Test
    @DisplayName("只接受带 expressionType 的信封，其余写法一律拒绝")
    void rejectsNonEnvelope() {
        // 裸条件树没有 expressionType
        BizException bare = assertThrows(BizException.class,
                () -> resolver.readCondition("${'" + escape(CONDITION_PARAMS) + "'}", "连线「f1」"));
        assertTrue(bare.getMessage().contains("expressionType"), bare.getMessage());

        // 老格式（后端改写出来的调用）不再支持
        assertThrows(BizException.class, () -> resolver.readCondition(
                "${flowUtils.evaluateCondition(execution, '" + escape(CONDITION_PARAMS) + "')}",
                "连线「f1」"));

        assertThrows(BizException.class,
                () -> resolver.readCondition("${runtime.exec('calc')}", "连线「f1」"));
    }

    // ------------------------------------------------------------------
    // bean 白名单
    // ------------------------------------------------------------------

    @Test
    @DisplayName("表达式里只能看见 flowUtils 与委派 bean")
    void exposesOnlyWhitelistedBeans() {
        Map<Object, Object> beans = resolver.registeredBeans();

        assertEquals(flowUtils, beans.get("flowUtils"));
        assertTrue(beans.get("helloDelegate") instanceof JavaDelegate);

        // 普通 Spring bean、Flowable 服务都不可见
        assertNull(beans.get("secretService"));
        assertNull(beans.get("runtimeService"));
        assertNull(beans.get("taskService"));
        // 非字符串 key 也安全
        assertNull(beans.get(Object.class));
        assertFalse(beans.containsKey("secretService"));

        // 生成的表达式里引用的 bean，必须在白名单里能解析到（防止 bean 名写错）
        String executable = resolver.toExecutable("${'" + escape(ENVELOPE) + "'}");
        String beanName = executable.substring("${".length(), executable.indexOf('.'));
        assertNotNull(beans.get(beanName), beanName);
    }

    // ------------------------------------------------------------------

    private StaticApplicationContext context() {
        StaticApplicationContext ctx = new StaticApplicationContext();
        ctx.getBeanFactory().registerSingleton("flowUtils", flowUtils);
        ctx.getBeanFactory().registerSingleton("helloDelegate", new HelloDelegate());
        // 服务任务 serviceTask:helloWorld 对应的 bean
        ctx.getBeanFactory().registerSingleton("helloService", new HelloDelegate());
        ctx.getBeanFactory().registerSingleton("secretService", new Object());
        ctx.refresh();
        return ctx;
    }

    static class HelloDelegate implements JavaDelegate {
        @Override
        public void execute(DelegateExecution execution) {
            // 测试用
        }
    }

    private String convert(String type, String params) {
        return resolver.toExecutable(literal(type, params));
    }

    private static String literal(String type, String params) {
        return "${'" + escape("{\"expressionType\":\"" + type + "\",\"params\":" + params + "}")
                + "'}";
    }

    private static String escape(String json) {
        return json.replace("\\", "\\\\").replace("'", "\\'");
    }

    private static String unescape(String value) {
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
}
