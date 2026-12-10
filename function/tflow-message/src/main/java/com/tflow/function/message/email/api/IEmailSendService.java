package com.tflow.function.message.email.api;

public interface IEmailSendService {
    /**
     * 发送邮件（使用默认主题）
     *
     * @param email   收件邮箱
     * @param content 邮件内容
     */
    void sendEmail(String email, String content);

    /**
     * 发送带自定义主题的邮件
     *
     * @param email   收件邮箱
     * @param subject 邮件主题
     * @param content 邮件内容
     */
    void sendEmail(String email, String subject, String content);
}
