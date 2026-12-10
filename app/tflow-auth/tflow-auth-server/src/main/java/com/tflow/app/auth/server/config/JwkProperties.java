package com.tflow.app.auth.server.config;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * JWK（签名密钥）配置。
 *
 * <p>绑定到 {@code oauth2.jwk.*} 配置项。读取后由
 * {@link JwtConfiguration} 解析 PKCS#8 PEM 私钥并构造
 * {@code JWKSource<SecurityContext>}，覆盖 Spring Authorization Server
 * 默认每次启动随机生成 RSA 密钥的行为。
 *
 * <p>生产环境建议把私钥放在环境变量里：
 * <pre>
 * oauth2:
 *   jwk:
 *     kid: auth-key-1
 *     algorithm: RS256
 *     private-key: ${OAUTH2_JWK_PRIVATE_KEY}
 * </pre>
 */
@ConfigurationProperties("oauth2.jwk")
@Validated
@Data
public class JwkProperties {

    /** JWK Key ID（也是 JWT header 里的 {@code kid}）。 */
    @NotBlank
    private String kid;

    /**
     * 签名算法。可选值：RS256 / RS384 / RS512。
     * 默认 RS256。
     */
    @NotBlank
    private String algorithm = "RS256";

    /**
     * PKCS#8 编码的 RSA 私钥（PEM 格式，含 {@code -----BEGIN PRIVATE KEY-----} 头尾）。
     * <p>仅支持 PKCS#8；若为 PKCS#1，请用 {@code openssl pkcs8 -topk8 -nocrypt} 转换。
     */
    @NotBlank
    private String privateKey;
}