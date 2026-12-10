package com.tflow.app.mfa.server.notify;

/**
 * 短信验证码投递抽象。
 *
 * <p>默认 {@link LoggingSmsCodeSender} 仅打印到日志，方便联调。
 */
public interface SmsCodeSender {

    /**
     * 投递 6 位验证码到指定手机号。
     *
     * @param destination 手机号（E.164 或国内 11 位）
     * @param code        6 位数字验证码
     * @param ttlSeconds  验证码有效期（秒）
     */
    void send(String destination, String code, long ttlSeconds);
}