package com.tflow.app.bpm.server.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 审批行为配置的注册入口（{@code bpm.approval.*}）。
 */
@Configuration
@EnableConfigurationProperties(ApprovalProperties.class)
public class ApprovalConfig {
}
