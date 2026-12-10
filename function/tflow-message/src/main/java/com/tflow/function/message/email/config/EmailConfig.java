package com.tflow.function.message.email.config;

import com.tflow.function.message.email.EmailCodeService;
import com.tflow.function.message.email.api.IEmailSendService;
import com.tflow.function.message.email.impl.AliEmailSendService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EmailConfig {

    @Bean
    public EmailCodeService emailCodeService() {
        return new EmailCodeService();
    }

    @Value("${email.aliyun.accessKey:}")
    private String accessKey;

    @Value("${email.aliyun.accessSecret:}")
    private String accessSecret;

    /**
     * 阿里云 DM 侧配置的发信账号
     */
    @Value("${email.aliyun.accountName:notify@notify.myservice.xin}")
    private String accountName;

    /**
     * 不指定主题时使用的默认主题
     */
    @Value("${email.aliyun.defaultSubject:系统通知}")
    private String defaultSubject;

    @Bean
    public IEmailSendService emailSendService() {
        return new AliEmailSendService(accessKey, accessSecret, accountName, defaultSubject);
    }
}
