package com.tflow.app.mfa.api.fallback;

import com.tflow.app.mfa.api.dto.EnrollRequest;
import com.tflow.app.mfa.api.dto.EnrollResponse;
import com.tflow.app.mfa.api.dto.EnrollVerifyRequest;
import com.tflow.app.mfa.api.dto.Factor;
import com.tflow.app.mfa.api.feign.MfaFeignClient;
import com.tflow.function.common.struct.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * 当 {@code mfa-server} 不可用时的 {@link MfaFeignClient} fallback。
 *
 * <p>返回值约定（与项目里 {@code UserDirectoryFallbackFactory} 一致）：
 * <ul>
 *     <li>{@link MfaFeignClient#listFactors()} → {@code Result.ok(emptyList())}
 *         （空列表，触发 auth-server {@code LoginAuthenticationSuccessHandler} 走
 *         {@code MFA-TOTP-SETUP-REQUIRED} 默认分支）</li>
 *     <li>{@link MfaFeignClient#enroll(EnrollRequest)} →
 *         {@code Result.error("MFA-SERVICE-UNAVAILABLE", cause.getMessage())}
 *         （让前端展示「MFA 服务暂时不可用」并允许重试）</li>
 *     <li>{@link MfaFeignClient#verifyAndActivate(EnrollVerifyRequest)} /
 *         {@link MfaFeignClient#verifyBoundTotp(EnrollVerifyRequest)} →
 *         {@code Result.error("MFA-SERVICE-UNAVAILABLE", cause.getMessage())}</li>
 * </ul>
 *
 * <p>本 fallback 默认在 {@code service.type=cluster}（生产）启用；
 * 本地单进程部署（如 {@code tflow-auth-single}）可关掉避免误报。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "service.type", havingValue = "cluster", matchIfMissing = true)
public class MfaFeignClientFallbackFactory implements FallbackFactory<MfaFeignClient> {

    @Override
    public MfaFeignClient create(Throwable cause) {
        log.warn("MfaFeignClient fallback triggered: {}", cause.getMessage());
        return new MfaFeignClient() {
            @Override
            public Result<List<Factor>> listFactors() {
                // 空列表 → auth-server 端走 SETUP_REQUIRED 错误码
                return Result.ok(Collections.emptyList());
            }

            @Override
            public Result<EnrollResponse> enroll(EnrollRequest request) {
                return Result.error("MFA-SERVICE-UNAVAILABLE",
                        cause.getMessage() != null ? cause.getMessage() : "MFA 服务暂时不可用");
            }

            @Override
            public Result<Factor> verifyAndActivate(EnrollVerifyRequest request) {
                return Result.error("MFA-SERVICE-UNAVAILABLE",
                        cause.getMessage() != null ? cause.getMessage() : "MFA 服务暂时不可用");
            }

            @Override
            public Result<Factor> verifyBoundTotp(EnrollVerifyRequest request) {
                return Result.error("MFA-SERVICE-UNAVAILABLE",
                        cause.getMessage() != null ? cause.getMessage() : "MFA 服务暂时不可用");
            }
        };
    }
}