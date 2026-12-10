package com.tflow.app.bpm.server.support.expression;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.common.engine.impl.persistence.deploy.DefaultDeploymentCache;
import org.flowable.spring.SpringProcessEngineConfiguration;
import org.flowable.spring.boot.EngineConfigurationConfigurer;
import org.springframework.stereotype.Component;

/**
 * 把 {@link BpmExpressionManager} 装进流程引擎。
 *
 * <p>时机：{@code EngineConfigurationConfigurer} 在引擎 {@code buildProcessEngine()} 之前执行，
 * 而 {@code initExpressionManager()} 只在 {@code expressionManager} 为空时才创建默认实现，
 * 所以这里替换后不会被覆盖。
 *
 * <p>因为绕过了引擎默认的创建流程，{@code initExpressionManager()} 里顺带做的几件事
 * —— 表达式缓存、pre/post EL 解析器、其它 {@code ExpressionManager} 配置回调 ——
 * 这里要按同样的顺序补上，行为才和自带管理器一致。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BpmExpressionEngineConfigurer implements EngineConfigurationConfigurer<SpringProcessEngineConfiguration> {

    private final BpmExpressionResolver resolver;

    @Override
    public void configure(SpringProcessEngineConfiguration configuration) {
        BpmExpressionManager manager = new BpmExpressionManager(
                configuration, resolver.registeredBeans(), resolver);
        copyEngineDefaults(configuration, manager);
        configuration.setExpressionManager(manager);
        log.info("已启用自定义表达式管理器：表达式内可见的 bean 仅限 flowUtils、JavaDelegate 与配置项 bpm.expression.beans");
    }

    private void copyEngineDefaults(SpringProcessEngineConfiguration configuration, BpmExpressionManager manager) {
        if (configuration.isExpressionCacheEnabled() && configuration.getExpressionCacheSize() > 0) {
            manager.setExpressionCache(new DefaultDeploymentCache<>(configuration.getExpressionCacheSize()));
            manager.setExpressionTextLengthCacheLimit(configuration.getExpressionTextLengthCacheLimit());
        }
        if (configuration.getPreDefaultELResolvers() != null) {
            configuration.getPreDefaultELResolvers().forEach(manager::addPreDefaultResolver);
        }
        if (configuration.getPreBeanELResolvers() != null) {
            configuration.getPreBeanELResolvers().forEach(manager::addPreBeanResolver);
        }
        if (configuration.getPostDefaultELResolvers() != null) {
            configuration.getPostDefaultELResolvers().forEach(manager::addPostDefaultResolver);
        }
        if (configuration.getExpressionManagerConfigurers() != null) {
            configuration.getExpressionManagerConfigurers().forEach(configurer -> configurer.accept(manager));
        }
    }
}
