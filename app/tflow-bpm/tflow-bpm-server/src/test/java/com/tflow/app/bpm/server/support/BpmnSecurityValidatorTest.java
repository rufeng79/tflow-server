package com.tflow.app.bpm.server.support;

import com.tflow.app.bpm.server.support.expression.BpmExpressionResolver;
import com.tflow.app.bpm.server.utils.FlowUtils;
import com.tflow.web.exception.BizException;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticApplicationContext;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * BPMN 安全校验：节点白名单 + 表达式白名单 + 条件结构
 */
class BpmnSecurityValidatorTest {

    private final StaticApplicationContext context = context();

    private final BpmnSecurityValidator validator = new BpmnSecurityValidator(
            new BpmExpressionResolver(new ObjectMapper(), context, new FlowUtils()));

    /** 服务任务里被引用的 JavaDelegate —— 与 HelloService 同名同类型，校验时要求解析得到 */
    private static StaticApplicationContext context() {
        StaticApplicationContext ctx = new StaticApplicationContext();
        ctx.getBeanFactory().registerSingleton("helloService", new HelloDelegate());
        ctx.refresh();
        return ctx;
    }

    static class HelloDelegate implements JavaDelegate {
        @Override
        public void execute(DelegateExecution execution) {
            // 测试用
        }
    }

    /** 服务任务：选设计器提供的 Hello World 服务 */
    private static final String SERVICE_LITERAL =
            "${'{&quot;expressionType&quot;:&quot;serviceTask:helloWorld&quot;,&quot;params&quot;:{}}'}";

    /** 新格式：整个表达式是一个 JSON 信封的字面量 */
    private static final String CONDITION_LITERAL =
            "${'{\"expressionType\":\"sequenceFlowCondition\",\"params\":"
                    + "{\"kind\":\"group\",\"logic\":\"all\",\"children\":"
                    + "[{\"kind\":\"rule\",\"variable\":\"start_amount\","
                    + "\"valueType\":\"number\",\"operator\":\"ge\",\"value\":\"20000\"}]}}'}";

    // ------------------------------------------------------------------
    // 节点白名单
    // ------------------------------------------------------------------

    @Test
    @DisplayName("设计器支持的节点可以通过")
    void allowsPaletteNodes() {
        String xml = process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="task"/>
                <userTask id="task" name="审批" flowable:assignee="1"/>
                <sequenceFlow id="f2" sourceRef="task" targetRef="end"/>
                <endEvent id="end"/>
                """);

        assertDoesNotThrow(() -> validator.validate(xml));
    }

    @Test
    @DisplayName("ScriptTask 被拒绝")
    void rejectsScriptTask() {
        String xml = process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="script"/>
                <scriptTask id="script" scriptFormat="groovy"/>
                """);

        BizException error = assertThrows(BizException.class, () -> validator.validate(xml));
        assertEquals("BPM-400", error.getErrorCode());
        assertTrue(error.getMessage().contains("ScriptTask"), error.getMessage());
    }

    @Test
    @DisplayName("子流程与调用活动被拒绝")
    void rejectsSubProcessAndCallActivity() {
        assertThrows(BizException.class, () -> validator.validate(process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="sub"/>
                <subProcess id="sub"/>
                """)));

        assertThrows(BizException.class, () -> validator.validate(process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="call"/>
                <callActivity id="call" calledElement="otherProcess"/>
                """)));
    }

    @Test
    @DisplayName("定时开始事件被拒绝")
    void rejectsTimerStartEvent() {
        String xml = process("""
                <startEvent id="start">
                  <timerEventDefinition><timeDuration>PT1H</timeDuration></timerEventDefinition>
                </startEvent>
                """);

        assertThrows(BizException.class, () -> validator.validate(xml));
    }

    // ------------------------------------------------------------------
    // 服务任务 / 监听器
    // ------------------------------------------------------------------

    @Test
    @DisplayName("服务任务只接受设计器提供的服务（JSON 信封）")
    void acceptsServiceTaskEnvelope() {
        assertDoesNotThrow(() -> validator.validate(process(
                "<serviceTask id=\"svc\" flowable:delegateExpression=\"" + SERVICE_LITERAL + "\"/>")));
    }

    @Test
    @DisplayName("服务任务不允许直接配置实现类 / 表达式 / 裸 bean 名")
    void rejectsRawServiceImplementation() {
        // 实现类 = 反射实例化任意类
        assertThrows(BizException.class, () -> validator.validate(process("""
                <serviceTask id="svc" flowable:class="com.tflow.app.bpm.server.service.HelloService"/>
                """)));

        // 表达式 = 任意 UEL
        assertThrows(BizException.class, () -> validator.validate(process("""
                <serviceTask id="svc" flowable:expression="${runtime.exec('calc')}"/>
                """)));

        // 裸代理表达式：绕过了设计器的服务选择
        assertThrows(BizException.class, () -> validator.validate(process("""
                <serviceTask id="svc" flowable:delegateExpression="${helloService}"/>
                """)));
    }

    @Test
    @DisplayName("服务任务没选服务时也要拦下")
    void rejectsEmptyServiceTask() {
        BizException error = assertThrows(BizException.class,
                () -> validator.validate(process("<serviceTask id=\"svc\"/>")));
        assertTrue(error.getMessage().contains("还没有选择"), error.getMessage());
    }

    @Test
    @DisplayName("服务任务的类型 / 参数必须符合白名单")
    void rejectsUnknownServiceTaskType() {
        // 未注册的服务
        assertThrows(BizException.class, () -> validator.validate(process(
                "<serviceTask id=\"svc\" flowable:delegateExpression=\""
                        + "${'{&quot;expressionType&quot;:&quot;serviceTask:formatDisk&quot;,&quot;params&quot;:{}}'}"
                        + "\"/>")));

        // 流转条件的信封不能拿来当服务实现
        assertThrows(BizException.class, () -> validator.validate(process(
                "<serviceTask id=\"svc\" flowable:delegateExpression=\"" + CONDITION_LITERAL + "\"/>")));

        // 该服务没有声明的参数
        assertThrows(BizException.class, () -> validator.validate(process(
                "<serviceTask id=\"svc\" flowable:delegateExpression=\""
                        + "${'{&quot;expressionType&quot;:&quot;serviceTask:helloWorld&quot;,"
                        + "&quot;params&quot;:{&quot;cmd&quot;:&quot;x&quot;}}'}"
                        + "\"/>")));
    }

    @Test
    @DisplayName("监听器同样受实现方式白名单约束")
    void checksListenerImplementation() {
        // 表达式实现 = 任意 UEL
        assertThrows(BizException.class, () -> validator.validate(process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="task"/>
                <userTask id="task" flowable:assignee="1">
                  <extensionElements>
                    <flowable:executionListener event="start"
                        flowable:expression="${runtime.exec('calc')}"/>
                  </extensionElements>
                </userTask>
                """)));

        // class 实现必须是白名单前缀内的类
        assertThrows(BizException.class, () -> validator.validate(process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="task"/>
                <userTask id="task" flowable:assignee="1">
                  <extensionElements>
                    <flowable:executionListener event="start" flowable:class="java.lang.Runtime"/>
                  </extensionElements>
                </userTask>
                """)));

        assertDoesNotThrow(() -> validator.validate(process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="task"/>
                <userTask id="task" flowable:assignee="1">
                  <extensionElements>
                    <flowable:executionListener event="start"
                        flowable:class="com.tflow.app.bpm.server.listener.AuditListener"/>
                  </extensionElements>
                </userTask>
                """)));
    }

    @Test
    @DisplayName("流程级事件监听器被拒绝")
    void rejectsProcessEventListener() {
        assertThrows(BizException.class, () -> validator.validate(process("""
                <extensionElements>
                  <flowable:eventListener events="ENTITY_CREATED" flowable:class="java.lang.Runtime"/>
                </extensionElements>
                <startEvent id="start"/>
                """)));
    }

    @Test
    @DisplayName("多个 process 时逐个校验，夹带的脚本流程也会被拦下")
    void checksEveryProcess() {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                             xmlns:flowable="http://flowable.org/bpmn"
                             targetNamespace="http://tflow.com/bpmn">
                  <process id="main" isExecutable="true">
                    <startEvent id="start"/>
                  </process>
                  <process id="evil" isExecutable="true">
                    <scriptTask id="script" scriptFormat="groovy"/>
                  </process>
                </definitions>
                """;
        BizException error = assertThrows(BizException.class, () -> validator.validate(xml));
        assertTrue(error.getMessage().contains("ScriptTask"), error.getMessage());
    }

    // ------------------------------------------------------------------
    // 用户任务上的表达式
    // ------------------------------------------------------------------

    @Test
    @DisplayName("处理人 / 会签的 JSON 信封按位置接受")
    void acceptsTypedUserTaskExpressions() {
        String director = envelopeLiteral("director", "{\"variable\":\"applyUserId\"}");
        String variable = envelopeLiteral("variable", "{\"name\":\"approver\"}");
        String collection = envelopeLiteral("strToList", "{\"value\":\"1,2,3\"}");
        String completion = envelopeLiteral("completionCondition", "{\"percentage\":100}");

        assertDoesNotThrow(() -> validator.validate(process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="task"/>
                <userTask id="task" name="审批" flowable:assignee="%s"/>
                <sequenceFlow id="f2" sourceRef="task" targetRef="end"/>
                <endEvent id="end"/>
                """.formatted(director))));

        assertDoesNotThrow(() -> validator.validate(process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="task"/>
                <userTask id="task" name="审批" flowable:candidateUsers="%s"/>
                <sequenceFlow id="f2" sourceRef="task" targetRef="end"/>
                <endEvent id="end"/>
                """.formatted(variable))));

        assertDoesNotThrow(() -> validator.validate(process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="task"/>
                <userTask id="task" name="会签" flowable:assignee="1">
                  <multiInstanceLoopCharacteristics isSequential="false"
                      flowable:collection="%s" flowable:elementVariable="approver">
                    <completionCondition>%s</completionCondition>
                  </multiInstanceLoopCharacteristics>
                </userTask>
                <sequenceFlow id="f2" sourceRef="task" targetRef="end"/>
                <endEvent id="end"/>
                """.formatted(collection, completion))));
    }

    @Test
    @DisplayName("处理人 / 会签上手写的 UEL 表达式全部拒绝")
    void rejectsRawUserTaskExpressions() {
        assertThrows(BizException.class, () -> validator.validate(userTaskXml(
                "flowable:assignee=\"${flowUtils.director(applyUserId)}\"")));
        assertThrows(BizException.class, () -> validator.validate(userTaskXml(
                "flowable:candidateUsers=\"${approver}\"")));

        assertThrows(BizException.class, () -> validator.validate(process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="task"/>
                <userTask id="task" name="会签" flowable:assignee="1">
                  <multiInstanceLoopCharacteristics isSequential="false"
                      flowable:collection="${flowUtils.strToList('1,2,3')}"
                      flowable:elementVariable="approver">
                    <completionCondition>${nrOfCompletedInstances/nrOfInstances >= 0.5}</completionCondition>
                  </multiInstanceLoopCharacteristics>
                </userTask>
                <sequenceFlow id="f2" sourceRef="task" targetRef="end"/>
                <endEvent id="end"/>
                """)));
    }

    @Test
    @DisplayName("会签信封的类型不能放错位置")
    void rejectsExpressionInWrongPosition() {
        String collection = envelopeLiteral("strToList", "{\"value\":\"1,2,3\"}");
        assertThrows(BizException.class, () -> validator.validate(userTaskXml(
                "flowable:assignee=\"" + collection + "\"")));
    }

    // ------------------------------------------------------------------
    // 出口完整性
    // ------------------------------------------------------------------

    @Test
    @DisplayName("用户任务必须指定处理人 / 候选人 / 候选组之一")
    void requiresAssigneeLike() {
        assertDoesNotThrow(() -> validator.validate(userTaskXml("flowable:assignee=\"1\"")));
        assertDoesNotThrow(() -> validator.validate(userTaskXml("flowable:candidateUsers=\"1,2\"")));
        assertDoesNotThrow(() -> validator.validate(userTaskXml("flowable:candidateGroups=\"dept:34\"")));

        BizException error = assertThrows(BizException.class,
                () -> validator.validate(userTaskXml("")));
        assertTrue(error.getMessage().contains("办理人"), error.getMessage());
    }

    @Test
    @DisplayName("排他网关的出口连线必须有流转条件，或设为默认分支")
    void requiresConditionOrDefaultOnGatewayOutgoing() {
        BizException error = assertThrows(BizException.class, () -> validator.validate(process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="gw"/>
                <exclusiveGateway id="gw" name="审批结果"/>
                <sequenceFlow id="f2" sourceRef="gw" targetRef="end"/>
                <endEvent id="end"/>
                """)));
        assertTrue(error.getMessage().contains("没有流转条件"), error.getMessage());

        // 设为默认分支就合法（默认分支不参与条件求值）
        assertDoesNotThrow(() -> validator.validate(process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="gw"/>
                <exclusiveGateway id="gw" default="f2"/>
                <sequenceFlow id="f2" sourceRef="gw" targetRef="end"/>
                <endEvent id="end"/>
                """)));
    }

    @Test
    @DisplayName("排他网关的默认分支必须是自己的出口连线")
    void rejectsDanglingDefaultFlow() {
        // f3 是合法的 IDREF（XSD 能过），但不是这条网关的出口
        BizException error = assertThrows(BizException.class, () -> validator.validate(process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="gw"/>
                <exclusiveGateway id="gw" default="f3"/>
                <sequenceFlow id="f2" sourceRef="gw" targetRef="end">
                  <conditionExpression xsi:type="tFormalExpression">%s</conditionExpression>
                </sequenceFlow>
                <endEvent id="end"/>
                <sequenceFlow id="f3" sourceRef="start" targetRef="end"/>
                """.formatted(CONDITION_LITERAL))));
        assertTrue(error.getMessage().contains("不是它的出口连线"), error.getMessage());
    }

    @Test
    @DisplayName("排他网关没有出口连线也要报错")
    void rejectsGatewayWithoutOutgoing() {
        BizException error = assertThrows(BizException.class, () -> validator.validate(process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="gw"/>
                <exclusiveGateway id="gw"/>
                """)));
        assertTrue(error.getMessage().contains("没有任何出口连线"), error.getMessage());
    }

    // ------------------------------------------------------------------
    // 流转条件
    // ------------------------------------------------------------------

    @Test
    @DisplayName("新格式 JSON 信封可以通过，原样保存（不改写）")
    void acceptsEnvelopeCondition() {
        assertDoesNotThrow(() -> validator.validate(conditionXml(CONDITION_LITERAL)));
    }

    @Test
    @DisplayName("老格式（flowUtils 调用）不再接受")
    void rejectsLegacyCondition() {
        String json = "{\"kind\":\"group\",\"logic\":\"any\",\"children\":"
                + "[{\"kind\":\"rule\",\"variable\":\"a\",\"valueType\":\"string\","
                + "\"operator\":\"eq\",\"value\":\"x\"}]}";
        assertThrows(BizException.class, () -> validator.validate(conditionXml(
                "${flowUtils.evaluateCondition(execution, '" + json + "')}")));
    }

    @Test
    @DisplayName("任意 UEL 条件被拒绝")
    void rejectsArbitraryUel() {
        BizException error = assertThrows(BizException.class,
                () -> validator.validate(conditionXml("${runtime.exec('calc')}")));
        assertTrue(error.getMessage().contains("f2"), error.getMessage());
    }

    @Test
    @DisplayName("条件 JSON 里的运算符 / 类型必须白名单")
    void rejectsUnknownOperator() {
        String json = "{\"expressionType\":\"sequenceFlowCondition\",\"params\":"
                + "{\"kind\":\"group\",\"logic\":\"all\",\"children\":"
                + "[{\"kind\":\"rule\",\"variable\":\"a\",\"valueType\":\"number\","
                + "\"operator\":\"drop table\",\"value\":\"1\"}]}}";
        assertThrows(BizException.class,
                () -> validator.validate(conditionXml("${'" + json + "'}")));
    }

    @Test
    @DisplayName("未知 expressionType 被拒绝")
    void rejectsUnknownExpressionType() {
        String json = "{\"expressionType\":\"script\",\"params\":{\"kind\":\"group\","
                + "\"logic\":\"all\",\"children\":[]}}";
        BizException error = assertThrows(BizException.class,
                () -> validator.validate(conditionXml("${'" + json + "'}")));
        assertTrue(error.getMessage().contains("script"), error.getMessage());
    }

    @Test
    @DisplayName("字面量里直接放裸条件树（没有 expressionType）被拒绝")
    void rejectsBareConditionInLiteral() {
        String json = "{\"kind\":\"group\",\"logic\":\"all\",\"children\":"
                + "[{\"kind\":\"rule\",\"variable\":\"a\",\"valueType\":\"string\","
                + "\"operator\":\"eq\",\"value\":\"x\"}]}";
        BizException error = assertThrows(BizException.class,
                () -> validator.validate(conditionXml("${'" + json + "'}")));
        assertTrue(error.getMessage().contains("expressionType"), error.getMessage());
    }

    // ------------------------------------------------------------------

    private static String conditionXml(String expression) {
        return process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="gw"/>
                <exclusiveGateway id="gw"/>
                <sequenceFlow id="f2" sourceRef="gw" targetRef="end">
                  <conditionExpression xsi:type="tFormalExpression">%s</conditionExpression>
                </sequenceFlow>
                <endEvent id="end"/>
                """.formatted(expression));
    }

    /** 把 JSON 信封做成 XML 属性可用的字面量：属性里的双引号要转义 */
    private static String envelopeLiteral(String type, String paramsJson) {
        String json = "{\"expressionType\":\"" + type + "\",\"params\":" + paramsJson + "}";
        return "${'" + json.replace("\"", "&quot;") + "'}";
    }

    /** 一个用户任务，attrs 传处理人 / 候选人相关的属性 */
    private static String userTaskXml(String attrs) {
        return process("""
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="task"/>
                <userTask id="task" name="审批" %s/>
                <sequenceFlow id="f2" sourceRef="task" targetRef="end"/>
                <endEvent id="end"/>
                """.formatted(attrs));
    }

    /**
     * 包一层最小的 BPMN 外壳：命名空间齐全，才能被 Flowable 解析
     */
    private static String process(String body) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                             xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                             xmlns:flowable="http://flowable.org/bpmn"
                             targetNamespace="http://tflow.com/bpmn">
                  <process id="demo" name="演示" isExecutable="true">
                %s
                  </process>
                </definitions>
                """.formatted(body);
    }
}
