package com.tflow.app.mfa.server.crypto;

import org.apache.commons.codec.binary.Base32;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;

/**
 * RFC 6238 TOTP 验证码校验器。
 *
 * <p>参数：
 * <ul>
 *     <li>算法：HMAC-SHA1（Google Authenticator / Authy 兼容）</li>
 *     <li>位数：6</li>
 *     <li>周期：30 秒</li>
 *     <li>时钟漂移容忍：±1 个周期（RFC 6238 §5.2 推荐）</li>
 * </ul>
 */
@Component
public class TotpCodeVerifier {

    private static final int DIGITS = 6;
    private static final int PERIOD_SECONDS = 30;
    private static final int WINDOW_TOLERANCE = 1; // ±1 周期

    private final Base32 base32Codec = new Base32();

    /**
     * 验证用户输入的 6 位 TOTP 码（向后兼容的 boolean 版本）。
     *
     * @param base32Secret 共享密钥明文（Base32）
     * @param userCode     用户提交的 6 位数字字符串
     * @return true 表示通过
     */
    public boolean verify(String base32Secret, String userCode) {
        return verifyAndGetCounter(base32Secret, userCode) >= 0L;
    }

    /**
     * 验证用户输入的 6 位 TOTP 码，并返回匹配到的具体时间计数器。
     *
     * <p>返回值的语义：
     * <ul>
     *     <li>{@code >= 0}：匹配成功，值为命中的 counter（{@code currentCounter() + offset}，
     *         offset ∈ [-WINDOW_TOLERANCE, +WINDOW_TOLERANCE]）。反重放 CAS 应使用
     *         {@code sign_count < matched} 作为更新谓词，可阻止「counter-1 码在 counter 码
     *         提交后重放」的边界场景。</li>
     *     <li>{@code -1L}：未通过（格式错 / Base32 解析失败 / 三个窗口都未命中）。</li>
     * </ul>
     *
     * @param base32Secret 共享密钥明文（Base32）
     * @param userCode     用户提交的 6 位数字字符串
     * @return 命中的 counter，或 {@code -1L} 表示未通过
     */
    public long verifyAndGetCounter(String base32Secret, String userCode) {
        if (userCode == null || !userCode.matches("^\\d{6}$")) {
            return -1L;
        }
        if (base32Secret == null || base32Secret.isEmpty()) {
            return -1L;
        }
        byte[] key;
        try {
            key = base32Codec.decode(base32Secret);
        } catch (IllegalArgumentException ex) {
            return -1L;
        }
        if (key.length == 0) {
            return -1L;
        }

        long counter = currentCounter();
        int provided = Integer.parseInt(userCode);
        // 顺序遍历 [-1, 0, +1]：第一次命中即返回；返回具体 counter 给反重放 CAS 用
        for (int i = -WINDOW_TOLERANCE; i <= WINDOW_TOLERANCE; i++) {
            long c = counter + i;
            if (constantTimeEquals(computeTotp(key, c), provided)) {
                return c;
            }
        }
        return -1L;
    }

    /**
     * 计算当前墙钟时间对应的时间计数器（{@code System.currentTimeMillis() / 1000L / 30L}）。
     */
    public long currentCounter() {
        return System.currentTimeMillis() / 1000L / PERIOD_SECONDS;
    }

    /**
     * 给定 Base32 共享密钥和时间计数器，计算对应的 6 位 TOTP 码（左侧补零）。
     *
     * <p>仅用于：
     * <ul>
     *     <li>单元测试：构造期望码</li>
     *     <li>诊断 / 调试：人工核对 Authenticator App 显示值</li>
     * </ul>
     * 生产代码不应调用此方法。
     */
    public String codeAt(String base32Secret, long counter) {
        byte[] key = base32Codec.decode(base32Secret);
        int v = computeTotp(key, counter);
        return String.format("%06d", v % 1_000_000);
    }

    /**
     * 计算给定时间计数器下的 TOTP 值（HMAC-SHA1 → 动态截断 → 取模 10^DIGITS）。
     */
    private int computeTotp(byte[] key, long counter) {
        try {
            byte[] data = ByteBuffer.allocate(8).putLong(counter).array();
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] h = mac.doFinal(data);

            // RFC 4226 §5.3 dynamic truncation
            int offset = h[h.length - 1] & 0x0F;
            int binary = ((h[offset] & 0x7F) << 24)
                    | ((h[offset + 1] & 0xFF) << 16)
                    | ((h[offset + 2] & 0xFF) << 8)
                    | (h[offset + 3] & 0xFF);
            return binary % (int) Math.pow(10, DIGITS);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HMAC-SHA1 unavailable", e);
        }
    }

    /**
     * 常时比较 6 位 TOTP（避免基于字符串比较的时序侧信道）。
     */
    private boolean constantTimeEquals(int expected, int provided) {
        int e = expected % 1_000_000;
        int p = provided % 1_000_000;
        // 用 32 位整数异或 + 位运算
        int diff = e ^ p;
        // 至少 20 bit 必须为 0（因 6 位数最大 ~20 bit 有效位），加上填充位
        return (diff & 0xFFFFFF) == 0 && e / 1_000_000 == p / 1_000_000;
    }
}