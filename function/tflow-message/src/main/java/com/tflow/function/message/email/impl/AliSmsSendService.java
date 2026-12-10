package com.tflow.function.message.email.impl;

import com.tflow.function.message.email.api.ISmsSendService;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class AliSmsSendService implements ISmsSendService {
    @Override
    public void sendSms(String phone, String content) {
        log.info("send sms , phone: {}, content: {}", phone, content);
    }
}
