package com.tflow.app.bpm.server.support.expression;

import com.tflow.app.bpm.server.utils.FlowUtils;
import org.flowable.common.engine.api.delegate.Expression;
import org.flowable.common.engine.impl.javax.el.ExpressionFactory;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.flowable.spring.SpringProcessEngineConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 表达式管理器：把 ${'<JSON>'} 换成真正的调用，并锁死表达式可见的 bean
 */
class BpmExpressionManagerTest {

    private final FlowUtils flowUtils = new FlowUtils();

    private final BpmExpressionResolver resolver = new BpmExpressionResolver(
            new ObjectMapper(), context(), flowUtils);

    private BpmExpressionManager manager() {
        SpringProcessEngineConfiguration configuration = new SpringProcessEngineConfiguration();
        BpmExpressionManager manager = new BpmExpressionManager(
                configuration, resolver.registeredBeans(), resolver);
        // 单元测试里没有引擎，手工补上 JUEL 的表达式工厂
        manager.setExpressionFactory(ExpressionFactory.newInstance());
        return manager;
    }

    @Test
    @DisplayName("${'<JSON>'} 被翻译成 flowUtils 调用，且 JUEL 语法合法")
    void rewritesEnvelopeExpression() {
        String json = "{\"expressionType\":\"sequenceFlowCondition\",\"params\":"
                + "{\"kind\":\"group\",\"logic\":\"all\",\"children\":[{\"kind\":\"rule\","
                + "\"variable\":\"applyUserId\",\"valueType\":\"user\",\"operator\":\"dept\","
                + "\"value\":\"34\",\"valueLabel\":\"行政部\"}]}}";

        Expression expression = manager().createExpression("${'" + json + "'}");

        assertTrue(expression.getExpressionText().startsWith(
                "${flowUtils.evaluateCondition(execution, '"), expression.getExpressionText());
        assertTrue(expression.getExpressionText().contains("行政部"), expression.getExpressionText());
    }

    @Test
    @DisplayName("服务任务的信封被翻译成 ${helloService}")
    void rewritesServiceTaskExpression() {
        String json = "{\"expressionType\":\"serviceTask:helloWorld\",\"params\":{}}";

        // 解析阶段 Flowable 会拿 delegateExpression 的原文调 createExpression，
        // 这里必须换成 bean 名本身：引擎要的是 JavaDelegate，由它去调 execute
        Expression expression = manager().createExpression("${'" + json + "'}");

        assertEquals("${helloService}", expression.getExpressionText());
    }

    @Test
    @DisplayName("手写的 UEL 表达式在解析阶段就被拒绝")
    void rejectsRawExpressions() {
        BpmExpressionManager manager = manager();

        assertThrows(com.tflow.web.exception.BizException.class,
                () -> manager.createExpression("${applyUserId}"));
        assertThrows(com.tflow.web.exception.BizException.class,
                () -> manager.createExpression("${nrOfCompletedInstances/nrOfInstances >= 0.5}"));
        // 普通字面量不是表达式，原样交给父类
        assertEquals("34", manager.createExpression("34").getExpressionText());
    }

    @Test
    @DisplayName("getBeans 只返回白名单，且不可写")
    void beansAreWhitelisted() {
        BpmExpressionManager manager = manager();

        assertEquals(flowUtils, manager.getBeans().get("flowUtils"));
        assertNotNull(manager.getBeans().get("helloDelegate"));
        assertNull(manager.getBeans().get("secretService"));
        assertNull(manager.getBeans().get("runtimeService"));
        assertThrows(UnsupportedOperationException.class,
                () -> manager.getBeans().put("evil", new Object()));
    }

    @Test
    @DisplayName("运行期往 ExpressionManager 里塞 bean 会被忽略")
    void ignoresRuntimeBeanReplacement() {
        BpmExpressionManager manager = manager();

        manager.setBeans(Map.of("runtimeService", new Object()));

        assertNull(manager.getBeans().get("runtimeService"));
        assertEquals(flowUtils, manager.getBeans().get("flowUtils"));
    }

    // ------------------------------------------------------------------

    private StaticApplicationContext context() {
        StaticApplicationContext ctx = new StaticApplicationContext();
        ctx.getBeanFactory().registerSingleton("flowUtils", flowUtils);
        ctx.getBeanFactory().registerSingleton("helloDelegate", new HelloDelegate());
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
}
