package com.tflow.app.mfa.server.notify;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 默认 {@link EmailCodeSender}：仅日志打印。
 *
 * <p>TODO：替换为 {@code tflow-message} 模块集成（生产邮件网关）。
 */
@Slf4j
@Component
public class LoggingEmailCodeSender implements EmailCodeSender {

    @Override
    public void send(String destination, String code, long ttlSeconds) {
        log.info("[MFA-EMAIL-CODE] destination={} code={} ttl={}s (DEV ONLY — replace with real email gateway)",
                destination, code, ttlSeconds);
    }
}