package com.tflow.app.mfa.server.crypto;

import org.apache.commons.codec.binary.Base32;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * TOTP 共享密钥加解密器。
 *
 * <p>明文：Base32 编码的 20 字节随机字节（Google Authenticator 兼容）。
 * <br>密文：{@code Base64(IV(12B) || ciphertext || GCM_TAG(16B))}，AES-256-GCM。
 *
 * <p>KEK 通过 {@code mfa.totp.kek} 配置（Base64 编码的 32 字节）。TODO：生产环境应改为 KMS / HSM 下发的 KEK。
 */
@Component
public class TotpSecretCipher {

    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    private final SecretKeySpec keySpec;
    private final SecureRandom random = new SecureRandom();
    private final Base32 base32Codec = new Base32();

    public TotpSecretCipher(@Value("${mfa.totp.kek}") String kekBase64) {
        byte[] kek = Base64.getDecoder().decode(kekBase64);
        if (kek.length != 32) {
            throw new IllegalStateException(
                    "mfa.totp.kek must be 32 bytes (AES-256), got " + kek.length);
        }
        this.keySpec = new SecretKeySpec(kek, "AES");
    }

    /**
     * 生成新的 Base32 编码的 TOTP 共享密钥（20 字节 → 32 字符 Base32）。
     */
    public String generateSecret() {
        byte[] raw = new byte[20];
        random.nextBytes(raw);
        // Base32 编码（不含 padding，Google Authenticator 兼容）
        return base32Codec.encodeAsString(raw).replace("=", "");
    }

    /**
     * AES-GCM 加密 Base32 明文 → 可直接入库的密文（Base64）。
     */
    public String encrypt(String plainBase32) {
        try {
            byte[] iv = new byte[IV_LEN];
            random.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ct = cipher.doFinal(plainBase32.getBytes(java.nio.charset.StandardCharsets.UTF_8));

            ByteBuffer buf = ByteBuffer.allocate(IV_LEN + ct.length);
            buf.put(iv).put(ct);
            return Base64.getEncoder().encodeToString(buf.array());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to encrypt TOTP secret", e);
        }
    }

    /**
     * AES-GCM 解密 → Base32 明文。
     */
    public String decrypt(String cipherBase64) {
        try {
            byte[] all = Base64.getDecoder().decode(cipherBase64);
            if (all.length < IV_LEN + TAG_BITS / 8) {
                throw new IllegalArgumentException("Cipher text too short");
            }
            byte[] iv = new byte[IV_LEN];
            System.arraycopy(all, 0, iv, 0, IV_LEN);
            byte[] ct = new byte[all.length - IV_LEN];
            System.arraycopy(all, IV_LEN, ct, 0, ct.length);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(TAG_BITS, iv));
            byte[] pt = cipher.doFinal(ct);
            return new String(pt, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to decrypt TOTP secret", e);
        }
    }
}