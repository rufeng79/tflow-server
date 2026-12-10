package com.tflow.function.message.email;

import org.springframework.beans.factory.annotation.Autowired;
import com.tflow.function.cache.api.ICache;

import java.util.concurrent.TimeUnit;

public class EmailCodeService {

    @Autowired
    private ICache iCache;

    // ==================== 发送前校验：是否可以发送验证码 ====================
    public void checkCanSend(String email) {
        // 1. 判断是否处于发送冷却
        String limitKey = EmailCodeConstant.PREFIX_EMAIL_LIMIT + email;
        if (iCache.exists(limitKey)) {
            long remainMs = iCache.ttl(limitKey);
            long remainSec = remainMs / 1000;
            throw new RuntimeException("发送过于频繁，请" + remainSec + "秒后重试");
        }

        // 2. 判断是否因为输错太多被锁定
        String errorLockKey = EmailCodeConstant.PREFIX_EMAIL_ERROR + email;
        Integer errorCount = iCache.get(errorLockKey);
        if (errorCount != null && errorCount >= EmailCodeConstant.MAX_ERROR_TIMES) {
            long remainMs = iCache.ttl(errorLockKey);
            long remainMin = remainMs / 1000 / 60;
            throw new RuntimeException("验证码错误次数过多，请" + remainMin + "分钟后重试");
        }
    }

    // ==================== 生成验证码 + 存入缓存 ====================
    public String createAndCacheCode(String email) {
        // 1. 生成验证码
        String code = EmailCodeGenerator.generateNumberCode(EmailCodeConstant.CODE_LENGTH);
        // 2. 验证码缓存，5分钟过期
        String codeKey = EmailCodeConstant.PREFIX_EMAIL_CODE + email;
        iCache.setEx(codeKey, code, EmailCodeConstant.CODE_EXPIRE_MIN, TimeUnit.MINUTES);

        // 3. 设置发送冷却key，60秒内禁止重发
        String limitKey = EmailCodeConstant.PREFIX_EMAIL_LIMIT + email;
        iCache.setEx(limitKey, "1", EmailCodeConstant.SEND_COOL_SEC, TimeUnit.SECONDS);

        return code;
    }

    // ==================== 校验验证码 ====================
    public boolean verifyCode(String email, String inputCode) {
        String errorKey = EmailCodeConstant.PREFIX_EMAIL_ERROR + email;
        String codeKey = EmailCodeConstant.PREFIX_EMAIL_CODE + email;

        // 锁定直接拒绝
        Integer errorCount = iCache.get(errorKey);
        if (errorCount != null && errorCount >= EmailCodeConstant.MAX_ERROR_TIMES) {
            return false;
        }

        // 缓存无验证码：过期/未发送
        String realCode = iCache.get(codeKey);
        if (realCode == null) {
            recordError(email);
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
            recordError(email);
            return false;
        }
    }

    // ==================== 记录错误次数 ====================
    private void recordError(String email) {
        String errorKey = EmailCodeConstant.PREFIX_EMAIL_ERROR + email;
        Integer count = iCache.get(errorKey);
        int newCount = count == null ? 1 : count + 1;
        // 错误计数统一锁定时长过期
        iCache.setEx(errorKey, newCount, EmailCodeConstant.LOCK_EXPIRE_MIN, TimeUnit.MINUTES);
    }

    // ==================== 主动手动作废当前邮箱验证码 ====================
    public void invalidCode(String email) {
        String codeKey = EmailCodeConstant.PREFIX_EMAIL_CODE + email;
        iCache.del(codeKey);
    }
}