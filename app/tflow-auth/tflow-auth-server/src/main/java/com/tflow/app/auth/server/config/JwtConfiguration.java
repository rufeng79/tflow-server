package com.tflow.app.auth.server.config;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.tflow.app.auth.server.context.FeignTenantContextHolder;
import com.tflow.app.sys.api.dto.UserCodes;
import com.tflow.app.sys.api.feign.UserFeignClient;
import com.tflow.function.common.security.entity.AuthUser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.token.DelegatingOAuth2TokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.JwtGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2AccessTokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2RefreshTokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;

import java.security.KeyFactory;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从 {@link JwkProperties} 读取 PKCS#8 PEM 私钥，构建 RSA JWK，
 * <p>
 * 注册成 {@link JWKSource}<{@link SecurityContext}> Bean，
 * <p>
 * 覆盖 Spring Authorization Server 默认每次启动重新生成 RSA 密钥的逻辑。
 *
 * <p>关键事实：
 * <ul>
 *   <li>{@code RSAKey.Builder} 只有 {@code Builder(RSAPublicKey)} 构造器，
 *       私钥通过 {@code .privateKey(RSAPrivateKey)} 追加。</li>
 *   <li>{@link JWKSet#toString()} 只写出公开字段（kty/n/e/kid/alg/use），
 *       不会泄露 d/p/q/dp/dq/qi。</li>
 *   <li>{@code JwtGenerator} 从 {@link RSAKey#keyID()} 取 {@code kid}、从
 *       {@link RSAKey#algorithm()} 取 {@code alg} 写入 JWS 头。</li>
 * </ul>
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(JwkProperties.class)
public class JwtConfiguration {

    /**
     * 匹配 PEM 块（含头尾 + base64 body）。
     */
    private static final Pattern PEM_BLOCK = Pattern.compile(
            "-----BEGIN (?:[A-Z0-9 ]+ )?PRIVATE KEY-----\\s*(.+?)\\s*-----END (?:[A-Z0-9 ]+ )?PRIVATE KEY-----",
            Pattern.DOTALL);

    @Bean
    public JWKSource<SecurityContext> jwkSource(JwkProperties props) {
        RSAPrivateKey privateKey = parsePkcs8Pem(props.getPrivateKey());
        RSAPublicKey publicKey = derivePublicKey((RSAPrivateCrtKey) privateKey);

        // JWSAlgorithm.parse 对未知算法抛 IllegalArgumentException（运行时异常），无需 try-catch
        JWSAlgorithm algorithm = JWSAlgorithm.parse(props.getAlgorithm());

        RSAKey rsaKey = new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyID(props.getKid())
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(algorithm)
                .build();

        return new ImmutableJWKSet<>(new JWKSet(rsaKey));
    }

    @Bean
    public OAuth2TokenGenerator<?> tokenGenerator(JWKSource<SecurityContext> jwkSource,
                                                  UserFeignClient userFeignClient) {
        JwtEncoder jwtEncoder = new NimbusJwtEncoder(jwkSource);
        JwtGenerator jwtGenerator = new JwtGenerator(jwtEncoder);
        jwtGenerator.setJwtCustomizer(tokenCustomizer(userFeignClient));

        OAuth2AccessTokenGenerator accessTokenGenerator = new OAuth2AccessTokenGenerator();
        OAuth2RefreshTokenGenerator refreshTokenGenerator = new OAuth2RefreshTokenGenerator();
        return new DelegatingOAuth2TokenGenerator(
                jwtGenerator, accessTokenGenerator, refreshTokenGenerator);
    }


    @Bean
    public JwtDecoder jwtDecoder(JWKSource<SecurityContext> jwkSource) {
        return NimbusJwtDecoder.withJwkSource(jwkSource).build();
    }

    /**
     * 往生成的 Access Token 里面放入自定义数据。
     *
     * <p>按 {@code context.getPrincipal()} 的实际类型分支：
     * <ul>
     *     <li>用户 token（{@code authorization_code} / {@code refresh_token}）——
     *         principal.getPrincipal() 是 {@link AuthUser}，写入 {@code user_id}</li>
     *     <li>服务间 token（{@code client_credentials}）——
     *         principal 是 {@link OAuth2ClientAuthenticationToken}，
     *         其 getPrincipal() 是 clientId 字符串（直接 cast 会抛 ClassCastException）。
     *         写入 {@code client_only=true} 和 {@code cid=<clientId>} 作为服务 token 标记。</li>
     * </ul>
     *
     * <p><b>组织信息在签发时实时解析：</b>部门 / 公司 / 子公司 / 顶级部门 / 岗位角色
     * 不沿用 {@link AuthUser} 里登录那一刻的快照，而是按 {@code userId} 现查一次
     * sys-server（{@link UserFeignClient#getCodesById}）。原因是 {@code refresh_token}
     * 流程的 principal 来自 {@code OAuth2Authorization} 里存的快照，不会重新 load 用户 ——
     * 用户在界面上切换岗位后，只有实时解析才能让新 token 带上新岗位的部门与岗位角色。
     *
     * <p>这里一律按<b>当前登录岗位</b>解析；用户管理列表「所属部门」列展示的是默认岗位部门，
     * 与 token 口径不同。
     *
     * <p>查询失败（sys-server 短暂不可用）时退回快照，保证签发不被阻断。
     *
     * <p>resource-server 侧的 {@code ServiceJwtAuthenticationConverter} 通过
     * {@code client_only} / {@code cid} 区分 token 类型，{@code /internal/**} 链路
     * 只放行带 {@code client_only=true} 的 token。
     */
    @Bean
    public OAuth2TokenCustomizer<JwtEncodingContext> tokenCustomizer(UserFeignClient userFeignClient) {
        return context -> {
            Authentication principal = context.getPrincipal();
            JwtClaimsSet.Builder claims = context.getClaims();

            if (principal.getPrincipal() instanceof AuthUser authUser) {
                // authorization_code / refresh_token：用户 token
                claims.claim("user_id", authUser.getUserId());
                claims.claim("username", authUser.getUsername());
                claims.claim("tenant_id", authUser.getTenantId());

                UserCodes latest = loadLatestCodes(userFeignClient, authUser);

                Long deptId = latest != null && latest.getDeptId() != null
                        ? latest.getDeptId() : authUser.getDeptId();
                Long companyId = latest != null && latest.getCompanyId() != null
                        ? latest.getCompanyId() : authUser.getCompanyId();
                Long subsidiaryId = latest != null && latest.getSubsidiaryId() != null
                        ? latest.getSubsidiaryId() : authUser.getSubsidiaryId();
                Long topDeptId = latest != null && latest.getTopDeptId() != null
                        ? latest.getTopDeptId() : authUser.getTopDeptId();
                // 当前登录岗位 —— 切岗后是否已经换过 token，前端靠它判断
                Long currentPostId = latest != null && latest.getCurrentPostId() != null
                        ? latest.getCurrentPostId() : authUser.getCurrentPostId();
                // 当前岗位对应的职务 + 等级 —— 单值：一张 token 只描述当前登录的那一个岗位
                Long positionId = latest != null && latest.getPositionId() != null
                        ? latest.getPositionId() : authUser.getPositionId();
                Integer positionLevel = latest != null && latest.getPositionLevel() != null
                        ? latest.getPositionLevel() : authUser.getPositionLevel();
                Set<String> postRoleCodes = latest != null
                        ? latest.getPostRoleCodes() : authUser.getPostRoleCodes();
                Set<String> userRoleCodes = latest != null
                        ? latest.getUserRoleCodes() : authUser.getUserRoleCodes();

                // 所属公司 / 子公司 / 部门 —— 业务侧按「发起人所在」圈候选人时要用
                if (companyId != null) {
                    claims.claim("company_id", companyId);
                }
                if (subsidiaryId != null) {
                    claims.claim("subsidiary_id", subsidiaryId);
                }
                if (deptId != null) {
                    claims.claim("dept_id", deptId);
                }
                // 顶级部门 —— 候选池「发起人所在 = 顶级部门」时按它圈人
                if (topDeptId != null) {
                    claims.claim("top_dept_id", topDeptId);
                }
                if (currentPostId != null) {
                    claims.claim("current_post_id", currentPostId);
                }
                // 当前岗位的职务 / 职级 —— 岗位部门已经由上面的 dept_id / top_dept_id 等表达，不再拼进编码
                if (positionId != null) {
                    claims.claim("position_id", positionId);
                }
                if (positionLevel != null) {
                    claims.claim("position_level", positionLevel);
                }

                // 角色 + 数据范围：{角色id:范围:部门id,部门id}
                claims.claim("post_role_codes", nullSafe(postRoleCodes));
                claims.claim("user_role_codes", nullSafe(userRoleCodes));
            } else if (principal instanceof OAuth2ClientAuthenticationToken clientAuth) {
                // client_credentials：服务间 token
                claims.claim("client_only", true);
                claims.claim("cid", clientAuth.getName());
                claims.claim("tenant_id", FeignTenantContextHolder.getTenantId());
            }
        };
    }

    /**
     * 实时取一次用户的最新组织信息；取不到返回 {@code null}，由调用方退回快照。
     */
    private UserCodes loadLatestCodes(UserFeignClient userFeignClient, AuthUser authUser) {
        if (userFeignClient == null || authUser.getUserId() == null || authUser.getTenantId() == null) {
            return null;
        }
        try {
            return userFeignClient.getCodesById(authUser.getTenantId(), authUser.getUserId());
        } catch (Exception e) {
            // 签发不能因为组织查询失败而中断 —— 退回登录时的快照
            log.warn("签发 token 时实时查询用户组织信息失败，退回快照: userId={}", authUser.getUserId(), e);
            return null;
        }
    }

    private static Set<String> nullSafe(Set<String> values) {
        return values == null ? new LinkedHashSet<>() : values;
    }

    /**
     * 从 {@link RSAPrivateCrtKey} 派生 {@link RSAPublicKey}。
     * {@code RSAPrivateCrtKey} 没有 {@code getPublicKey()}（那是 {@code java.security.PrivateKey} 工具类的语义），
     * 需要用 modulus + publicExponent 通过 {@link RSAPublicKeySpec} 重建。
     */
    private static RSAPublicKey derivePublicKey(RSAPrivateCrtKey privateKey) {
        try {
            KeyFactory factory = KeyFactory.getInstance("RSA");
            return (RSAPublicKey) factory.generatePublic(
                    new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent()));
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("从 PKCS#8 私钥派生 RSA 公钥失败", e);
        }
    }

    /**
     * 把 PKCS#8 PEM 字符串解析成 {@link RSAPrivateKey}。
     * 仅支持 {@code -----BEGIN PRIVATE KEY-----}（PKCS#8）；
     * 若提供的是 {@code -----BEGIN RSA PRIVATE KEY-----}（PKCS#1），
     * 抛 {@link IllegalStateException} 并提示转换命令。
     */
    static RSAPrivateKey parsePkcs8Pem(String pem) {
        if (pem == null || pem.isBlank()) {
            throw new IllegalStateException("JWK private-key 不能为空");
        }

        // 必须显式是 PKCS#8 头（带 "BEGIN PRIVATE KEY"，没有 "BEGIN RSA PRIVATE KEY"）
        boolean isPkcs8 = pem.contains("-----BEGIN PRIVATE KEY-----")
                && !pem.contains("-----BEGIN RSA PRIVATE KEY-----")
                && !pem.contains("-----BEGIN ENCRYPTED PRIVATE KEY-----");
        if (!isPkcs8) {
            throw new IllegalStateException(
                    "JWK private-key 不是合法的 PKCS#8 PEM。"
                            + "若为 PKCS#1 格式（-----BEGIN RSA PRIVATE KEY-----），请用 `openssl pkcs8 -topk8 -nocrypt` 转换。");
        }

        Matcher m = PEM_BLOCK.matcher(pem);
        if (!m.find()) {
            throw new IllegalStateException("JWK private-key PEM 头尾缺失或不规范");
        }
        byte[] der;
        try {
            der = Base64.getMimeDecoder().decode(m.group(1));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "JWK private-key base64 解码失败：" + e.getMessage(), e);
        }
        try {
            KeyFactory factory = KeyFactory.getInstance("RSA");
            return (RSAPrivateKey) factory.generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前 JDK 不支持 RSA KeyFactory", e);
        } catch (InvalidKeySpecException e) {
            throw new IllegalStateException(
                    "JWK private-key 不是合法的 PKCS#8 编码（DER 解码后 KeyFactory 拒绝）", e);
        } catch (ClassCastException e) {
            throw new IllegalStateException(
                    "JWK private-key 解出后不是 RSAPrivateKey（需要 RSA 私钥，ECDSA 等暂不支持）", e);
        }
    }
}