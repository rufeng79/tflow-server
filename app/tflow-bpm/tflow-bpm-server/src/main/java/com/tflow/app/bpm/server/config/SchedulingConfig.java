package com.tflow.app.bpm.server.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 开启定时任务（目前只有临时附件清理）。
 *
 * <p>bpm-server 里没有别的 {@code @Scheduled}，全局开一次即可。
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
