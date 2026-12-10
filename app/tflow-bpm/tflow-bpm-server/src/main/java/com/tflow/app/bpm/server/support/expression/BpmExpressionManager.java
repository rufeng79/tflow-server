package com.tflow.app.bpm.server.support.expression;

import lombok.extern.slf4j.Slf4j;
import org.flowable.common.engine.api.delegate.Expression;
import org.flowable.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.flowable.engine.impl.el.ProcessExpressionManager;
import org.flowable.engine.impl.interceptor.DelegateInterceptor;

import java.util.Collections;
import java.util.Map;

/**
 * 自定义表达式管理器 —— 接管「BPMN 里的表达式字符串 → 可执行表达式」这一步。
 *
 * <p>BPMN 里存的是设计器写的 {@code ${'<JSON>'}}，这里在交给 JUEL 之前换成真正的调用：
 * <pre>
 * ${'{"expressionType":"sequenceFlowCondition","params":{...}}'}
 *   ↓ {@link BpmExpressionResolver#toExecutable}
 * ${flowUtils.evaluateCondition(execution, '{...}')}
 * </pre>
 *
 * <p>{@link #getBeans()} 只返回启动时注册的白名单（{@code flowUtils} + 委派 bean），
 * 引擎默认行为是把整个 Spring 容器塞进 UEL（{@code SpringBeanFactoryProxyMap}），
 * 那样表达式里能调到任意服务；这里收窄之后 {@code ${runtimeService...}} 一律解析不到。
 *
 * <p>为什么不用 {@code ProcessEngineConfigurationImpl.addExpressionManagerConfigurer}：
 * 那个钩子只能改已创建实例的属性，没法替换 {@code createExpression} 的实现，
 * 所以由 {@link BpmExpressionEngineConfigurer} 在引擎 init 之前整体换掉管理器
 * （{@code initExpressionManager()} 只在字段为空时才新建，替换不会被覆盖）。
 */
@Slf4j
public class BpmExpressionManager extends ProcessExpressionManager {

    private final BpmExpressionResolver resolver;

    /** 只读视图，外部拿不到可写的 Map */
    private final Map<Object, Object> beansView;

    public BpmExpressionManager(ProcessEngineConfigurationImpl configuration,
                                Map<Object, Object> beans,
                                BpmExpressionResolver resolver) {
        // DelegateInterceptor 在引擎 init 里才创建，这里传一个延迟解析的壳，避免拿到 null
        super(lazyDelegateInterceptor(configuration), beans);
        this.resolver = resolver;
        this.beansView = Collections.unmodifiableMap(beans);
    }

    @Override
    public Expression createExpression(String expression) {
        return super.createExpression(resolver.toExecutable(expression));
    }

    /**
     * 表达式里能看见的 bean —— 只有白名单
     */
    @Override
    public Map<Object, Object> getBeans() {
        return beansView;
    }

    /**
     * 白名单只能由构造时传入，运行期再往里塞 bean 一律忽略
     */
    @Override
    public void setBeans(Map<Object, Object> beans) {
        log.warn("忽略对表达式 bean 的替换，表达式可见的 bean 只能是启动时注册的白名单");
    }

    private static DelegateInterceptor lazyDelegateInterceptor(ProcessEngineConfigurationImpl configuration) {
        return invocation -> {
            DelegateInterceptor interceptor = configuration.getDelegateInterceptor();
            if (interceptor == null) {
                throw new IllegalStateException("流程引擎尚未初始化 DelegateInterceptor，无法执行表达式");
            }
            interceptor.handleInvocation(invocation);
        };
    }
}
