package com.tflow.function.message.email.impl;

import com.aliyun.dm20151123.Client;
import com.aliyun.tea.TeaException;
import com.tflow.function.message.email.api.IEmailSendService;
import lombok.extern.slf4j.Slf4j;

/**
 * 阿里云邮件推送（DM）实现。
 *
 * <p>未配置 accessKey / accessSecret 时不初始化客户端，发送时只记日志，
 * 方便本地 / 测试环境在没有邮件网关的情况下联调。
 */
@Slf4j
public class AliEmailSendService implements IEmailSendService {

    /**
     * 发信账号（阿里云 DM 侧配置的发信地址）
     */
    private final String accountName;

    /**
     * 默认主题
     */
    private final String defaultSubject;

    /**
     * 未配置 AK/SK 时为 null，发送时降级为日志
     */
    private final Client client;

    public AliEmailSendService(String accessKey, String accessSecret) {
        this(accessKey, accessSecret, "notify@notify.myservice.xin", "系统通知");
    }

    public AliEmailSendService(String accessKey, String accessSecret, String accountName, String defaultSubject) {
        this.accountName = accountName;
        this.defaultSubject = defaultSubject;
        if (isBlank(accessKey) || isBlank(accessSecret)) {
            log.warn("[EMAIL] 未配置 email.aliyun.accessKey / accessSecret，邮件不会真正发出");
            this.client = null;
            return;
        }
        // 工程代码建议使用更安全的无AK方式，凭据配置方式请参见：https://help.aliyun.com/document_detail/378657.html。
        com.aliyun.teaopenapi.models.Config config = new com.aliyun.teaopenapi.models.Config()
                .setAccessKeyId(accessKey)
                .setAccessKeySecret(accessSecret);
        // Endpoint 请参考 https://api.aliyun.com/product/Dm
        config.endpoint = "dm.aliyuncs.com";
        try {
            this.client = new Client(config);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void sendEmail(String email, String content) {
        sendEmail(email, defaultSubject, content);
    }

    @Override
    public void sendEmail(String email, String subject, String content) {
        if (client == null) {
            log.warn("[EMAIL] 邮件未发送（没有可用的邮件网关）。to={} subject={} content={}", email, subject, content);
            return;
        }

        com.aliyun.dm20151123.models.SingleSendMailRequest singleSendMailRequest = new com.aliyun.dm20151123.models.SingleSendMailRequest()
                .setAccountName(accountName)
                .setAddressType(1)
                .setReplyToAddress(false)
                .setToAddress(email)
                .setSubject(subject)
                .setTextBody(content);
        com.aliyun.teautil.models.RuntimeOptions runtime = new com.aliyun.teautil.models.RuntimeOptions();
        try {
            client.singleSendMailWithOptions(singleSendMailRequest, runtime);
            log.info("[EMAIL] 邮件已发送。to={} subject={}", email, subject);
        } catch (TeaException error) {
            // 发送失败要抛出去，调用方据此回滚事务（比如"创建用户 + 下发初始密码"）
            log.error("[EMAIL] 邮件发送失败。to={} subject={} message={}", email, subject, error.getMessage());
            throw new RuntimeException("邮件发送失败: " + error.getMessage(), error);
        } catch (Exception e) {
            log.error("[EMAIL] 邮件发送失败。to={} subject={}", email, subject, e);
            throw new RuntimeException("邮件发送失败: " + e.getMessage(), e);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
