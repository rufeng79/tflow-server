package com.tflow.app.mfa.server.notify;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 默认 {@link SmsCodeSender}：仅日志打印。
 *
 * <p>TODO：替换为 {@code tflow-message} 模块集成（生产短信网关）。
 */
@Slf4j
@Component
public class LoggingSmsCodeSender implements SmsCodeSender {

    @Override
    public void send(String destination, String code, long ttlSeconds) {
        log.info("[MFA-SMS-CODE] destination={} code={} ttl={}s (DEV ONLY — replace with real SMS gateway)",
                destination, code, ttlSeconds);
    }
}