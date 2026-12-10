package com.tflow.function.message.email;

import java.security.SecureRandom;

public class PhoneCodeGenerator {
    private static final SecureRandom RANDOM = new SecureRandom();
    // 纯数字字符集
    private static final String NUMBER_CHARS = "0123456789";
    // 数字+大小写字母（可选复杂模式）
    private static final String ALL_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";

    /**
     * 生成6位数字验证码（推荐，易输入）
     */
    public static String generateNumberCode(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            int idx = RANDOM.nextInt(NUMBER_CHARS.length());
            sb.append(NUMBER_CHARS.charAt(idx));
        }
        return sb.toString();
    }

    /**
     * 生成数字+字母混合验证码（安全性更高）
     */
    public static String generateMixCode(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            int idx = RANDOM.nextInt(ALL_CHARS.length());
            sb.append(ALL_CHARS.charAt(idx));
        }
        return sb.toString();
    }
}
