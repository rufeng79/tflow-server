package com.tflow.app.bpm.server.support;

import lombok.RequiredArgsConstructor;
import org.flowable.common.engine.api.delegate.event.FlowableEventListener;
import org.flowable.spring.SpringProcessEngineConfiguration;
import org.flowable.spring.boot.EngineConfigurationConfigurer;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 把业务监听器注册到流程引擎 —— 引擎级事件监听器。
 *
 * <p>不用往 BPMN 里塞 taskListener：设计器产出的 XML 不用改，
 * 所有流程（老的、新的）都自动被监听。
 *
 * <p>注册三个：
 * <ul>
 *   <li>{@link BizTaskEventListener} —— 任务事件 → {@code bpm_ru_task}（待办 / 已办）</li>
 *   <li>{@link BizActivityEventListener} —— activity 事件 → {@code bpm_ru_activity}（流程轨迹）</li>
 *   <li>{@link FlowFinishArchiveListener} —— 流程结束 → 复制进 {@code bpm_*_his}（归档）</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class BizTaskEngineConfigurer implements EngineConfigurationConfigurer<SpringProcessEngineConfiguration> {

    private final BizTaskEventListener bizTaskEventListener;

    private final BizActivityEventListener bizActivityEventListener;

    private final FlowFinishArchiveListener flowFinishArchiveListener;

    @Override
    public void configure(SpringProcessEngineConfiguration processEngineConfiguration) {
        List<FlowableEventListener> listeners = new ArrayList<>();
        if (processEngineConfiguration.getEventListeners() != null) {
            listeners.addAll(processEngineConfiguration.getEventListeners());
        }
        listeners.add(bizTaskEventListener);
        listeners.add(bizActivityEventListener);
        listeners.add(flowFinishArchiveListener);
        processEngineConfiguration.setEventListeners(listeners);
    }
}
