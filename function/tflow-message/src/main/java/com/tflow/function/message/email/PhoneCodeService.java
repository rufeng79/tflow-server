package com.tflow.function.message.email;

import org.springframework.beans.factory.annotation.Autowired;
import com.tflow.function.cache.api.ICache;

import java.util.concurrent.TimeUnit;

public class PhoneCodeService {

    @Autowired
    private ICache iCache;

    // ==================== 发送前校验：是否可以发送验证码 ====================
    public void checkCanSend(String phone) {
        // 1. 判断是否处于发送冷却
        String limitKey = PhoneCodeConstant.PREFIX_PHONE_LIMIT + phone;
        if (iCache.exists(limitKey)) {
            long remainMs = iCache.ttl(limitKey);
            long remainSec = remainMs / 1000;
            throw new RuntimeException("发送过于频繁，请" + remainSec + "秒后重试");
        }

        // 2. 判断是否因为输错太多被锁定
        String errorLockKey = PhoneCodeConstant.PREFIX_PHONE_ERROR + phone;
        Integer errorCount = iCache.get(errorLockKey);
        if (errorCount != null && errorCount >= PhoneCodeConstant.MAX_ERROR_TIMES) {
            long remainMs = iCache.ttl(errorLockKey);
            long remainMin = remainMs / 1000 / 60;
            throw new RuntimeException("验证码错误次数过多，请" + remainMin + "分钟后重试");
        }
    }

    // ==================== 生成验证码 + 存入缓存 ====================
    public String createAndCacheCode(String phone) {
        // 1. 生成验证码
        String code = PhoneCodeGenerator.generateNumberCode(PhoneCodeConstant.CODE_LENGTH);
        // 2. 验证码缓存，5分钟过期
        String codeKey = PhoneCodeConstant.PREFIX_PHONE_CODE + phone;
        iCache.setEx(codeKey, code, PhoneCodeConstant.CODE_EXPIRE_MIN, TimeUnit.MINUTES);

        // 3. 设置发送冷却key，60秒内禁止重发
        String limitKey = PhoneCodeConstant.PREFIX_PHONE_LIMIT + phone;
        iCache.setEx(limitKey, "1", PhoneCodeConstant.SEND_COOL_SEC, TimeUnit.SECONDS);

        return code;
    }

    // ==================== 校验验证码 ====================
    public boolean verifyCode(String phone, String inputCode) {
        String errorKey = PhoneCodeConstant.PREFIX_PHONE_ERROR + phone;
        String codeKey = PhoneCodeConstant.PREFIX_PHONE_CODE + phone;

        // 锁定直接拒绝
        Integer errorCount = iCache.get(errorKey);
        if (errorCount != null && errorCount >= PhoneCodeConstant.MAX_ERROR_TIMES) {
            return false;
        }

        // 缓存无验证码：过期/未发送
        String realCode = iCache.get(codeKey);
        if (realCode == null) {
            recordError(phone);
            return false;
        }

        // 验证码匹配成功
        if (realCode.equals(inputCode)) {
            // 校验成功：清空验证码、清空错误计数
            iCache.del(codeKey);
            iCache.del(errorKey);
            return true;
        } else {
            // 校验失败：错误次数+1
            recordError(phone);
            return false;
        }
    }

    // ==================== 记录错误次数 ====================
    private void recordError(String phone) {
        String errorKey = PhoneCodeConstant.PREFIX_PHONE_ERROR + phone;
        Integer count = iCache.get(errorKey);
        int newCount = count == null ? 1 : count + 1;
        // 错误计数统一锁定时长过期
        iCache.setEx(errorKey, newCount, PhoneCodeConstant.LOCK_EXPIRE_MIN, TimeUnit.MINUTES);
    }

    // ==================== 主动手动作废当前手机号验证码 ====================
    public void invalidCode(String phone) {
        String codeKey = PhoneCodeConstant.PREFIX_PHONE_CODE + phone;
        iCache.del(codeKey);
    }
}
