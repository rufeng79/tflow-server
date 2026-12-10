package com.tflow.function.message.email.config;

import com.tflow.function.message.email.PhoneCodeService;
import com.tflow.function.message.email.api.ISmsSendService;
import com.tflow.function.message.email.impl.AliSmsSendService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class PhoneConfig {

    @Bean
    public ISmsSendService smsSendService() {
        return new AliSmsSendService();
    }

    @Bean
    public PhoneCodeService phoneCodeService() {
        return new PhoneCodeService();
    }
}
