package com.tflow.app.bpm.server.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.flowable.variable.api.persistence.entity.VariableInstance;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class HelloService implements JavaDelegate {

    /**
     * 引擎运行时服务 —— 用 {@link ObjectProvider} 延迟取，直接注入会在引擎配置阶段形成循环
     * （监听器 → writer → runtimeService → engineConfiguration → 监听器）。
     */
    private final ObjectProvider<RuntimeService> runtimeServiceProvider;

    @Override
    public void execute(DelegateExecution execution) {
        Map<String, VariableInstance> variableInstances = runtimeServiceProvider.getIfAvailable().getVariableInstances(execution.getId());

        execution.setVariable(execution.getCurrentActivityId() + "_say","Hello, World");

        variableInstances = runtimeServiceProvider.getIfAvailable().getVariableInstances(execution.getId());

        log.info("服务节点 hello..");
    }
}
