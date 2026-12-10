package com.tflow.app.mfa.server.crypto;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/**
 * 一次性备份恢复码生成器。
 *
 * <p>每个码 8 位，字符集 {@code 0-9A-F}（36^8 ≈ 2.8 × 10^12 组合，碰撞概率极低）。
 * <br>明文仅返回一次给用户；入库存 bcrypt hash。
 */
@Component
public class BackupCodeGenerator {

    private static final int CODE_COUNT = 8;
    private static final int CODE_LEN = 8;
    private static final char[] ALPHABET = "0123456789ABCDEF".toCharArray();

    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();

    public record Generated(int codeCount, List<String> plainCodes, List<String> hashedCodes) { }

    /**
     * 生成 8 个新码：返回明文列表 + 各自的 bcrypt hash 列表（同样顺序）。
     */
    public Generated generate() {
        List<String> plain = new ArrayList<>(CODE_COUNT);
        List<String> hashed = new ArrayList<>(CODE_COUNT);
        for (int i = 0; i < CODE_COUNT; i++) {
            String code = randomCode();
            plain.add(code);
            hashed.add(bcrypt.encode(code));
        }
        return new Generated(CODE_COUNT, plain, hashed);
    }

    /**
     * 比对用户输入的码与存储的 hash 数组（任一匹配即通过）。
     */
    public boolean matchesAny(String code, List<String> hashedCodes) {
        if (code == null || hashedCodes == null) {
            return false;
        }
        for (String h : hashedCodes) {
            if (bcrypt.matches(code, h)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 从 hash 列表中移除已用码，返回新列表（仍按原顺序）。
     */
    public List<String> removeHash(String code, List<String> hashedCodes) {
        List<String> remaining = new ArrayList<>(hashedCodes.size());
        for (String h : hashedCodes) {
            if (!bcrypt.matches(code, h)) {
                remaining.add(h);
            }
        }
        return remaining;
    }

    private String randomCode() {
        char[] buf = new char[CODE_LEN];
        for (int i = 0; i < CODE_LEN; i++) {
            buf[i] = ALPHABET[random.nextInt(ALPHABET.length)];
        }
        return new String(buf);
    }
}