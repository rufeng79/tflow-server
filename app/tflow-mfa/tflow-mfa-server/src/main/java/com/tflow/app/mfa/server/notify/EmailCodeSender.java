package com.tflow.app.mfa.server.notify;

/**
 * 邮件验证码投递抽象（解耦，便于接真实邮件网关）。
 *
 * <p>生产实现应使用 {@code tflow-message} 模块或独立 SMTP / SendGrid 客户端；
 * 默认 {@link LoggingEmailCodeSender} 仅打印到日志，方便联调。
 */
public interface EmailCodeSender {

    /**
     * 投递 6 位验证码到指定邮箱。
     *
     * @param destination 收件人邮箱
     * @param code        6 位数字验证码
     * @param ttlSeconds  验证码有效期（秒）
     */
    void send(String destination, String code, long ttlSeconds);
}