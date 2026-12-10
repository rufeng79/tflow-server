package com.tflow.app.sys.server.support;

import java.security.SecureRandom;

/**
 * 随机密码生成器 —— docs/API.md §16.3.4 / §16.3.7。
 *
 * <p>字符集：{@code A-Z} {@code a-z} {@code 0-9} {@code ~ @ # $ % ^ &}，长度 16 位。
 * 用 {@link SecureRandom} 而不是 {@code Random}，避免密码可被预测。
 */
public final class RandomPasswordGenerator {

    /**
     * 密码长度
     */
    public static final int PASSWORD_LENGTH = 16;

    /**
     * 允许的字符集
     */
    private static final char[] CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789~@#$%^&".toCharArray();

    private static final SecureRandom RANDOM = new SecureRandom();

    private RandomPasswordGenerator() {
    }

    /**
     * 生成一个随机密码（明文，仅用于邮件下发，不要落库）
     */
    public static String generate() {
        StringBuilder password = new StringBuilder(PASSWORD_LENGTH);
        for (int i = 0; i < PASSWORD_LENGTH; i++) {
            password.append(CHARS[RANDOM.nextInt(CHARS.length)]);
        }
        return password.toString();
    }
}
