package com.tflow.function.message.email.api;

public interface ISmsSendService {
    /**
     * 发送验证码短信
     *
     * @param phone  收件手机号
     * @param content 短信内容
     */
    void sendSms(String phone, String content);
}
