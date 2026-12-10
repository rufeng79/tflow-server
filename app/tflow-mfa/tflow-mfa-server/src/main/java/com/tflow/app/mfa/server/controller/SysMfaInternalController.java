package com.tflow.app.mfa.server.controller;

import com.tflow.function.common.security.UserUtils;
import com.tflow.function.common.struct.Result;
import com.tflow.app.mfa.api.dto.EnrollRequest;
import com.tflow.app.mfa.api.dto.EnrollResponse;
import com.tflow.app.mfa.api.dto.EnrollVerifyRequest;
import com.tflow.app.mfa.api.dto.Factor;
import com.tflow.app.mfa.api.dto.FactorStatus;
import com.tflow.app.mfa.api.dto.FactorType;
import com.tflow.app.mfa.api.feign.MfaFeignClient;
import com.tflow.app.mfa.server.service.SysMfaFactorService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 内部 MFA 端点（{@code /internal/mfa} 命名空间）— 给
 * {@code tflow-security-authorization-server} 通过 {@link MfaFeignClient} 调用。
 *
 * <p>与面向用户的前端控制器 {@link MfaFactorController}（{@code /api/mfa-server}）错开：
 * <ul>
 *     <li>{@code /api/mfa-server} — 用户登录后的绑定 / 解绑 / 列表等用户态操作</li>
 *     <li>{@code /internal/mfa} — 服务间调用，当前仅 auth-server
 *         {@code LoginAuthenticationSuccessHandler} +
 *         {@code MfaTotpVerificationController} 消费</li>
 * </ul>
 *
 * <p>返回 DTO 用 {@code tflow-mfa-client} 的精简版（{@link Factor} 仅
 * {@code id/factorType/status}；{@link EnrollResponse} 字段与本地版同名对齐）；
 * auth-server 不需要本地版的额外字段（{@code target/enrolledAt/lastUsedAt/createTime/updateTime}）。
 *
 * <p>鉴权：依赖 {@code tflow-security-resource-server} 的 JWT 解析
 * （Feign 端 {@code tflow-open-feign.FeignConfig} 会从上游
 * {@code SecurityContextHolder} 透传 JWT；本端用 {@link UserUtils#currentUserId()} 取 userId）。
 *
 * <p><b>为什么不复用 {@code MfaFactorController}：</b>
 * <ol>
 *     <li>路径前缀不同（{@code /api/mfa-server} vs {@code /internal/mfa}）</li>
 *     <li>DTO 类型不同（本地 {@code com.tflow.app.mfa.server.dto.Factor} vs 客户端
 *         {@code com.tflow.app.mfa.api.dto.Factor}）；模块边界要清</li>
 *     <li>{@code MfaFactorController} 暴露用户态操作（enroll / unbind）不应给服务间调用</li>
 * </ol>
 */
@RestController
@RequestMapping("/internal/mfa")
@RequiredArgsConstructor
public class SysMfaInternalController implements MfaFeignClient {

    private final SysMfaFactorService factorService;

    @Override
    public Result<List<Factor>> listFactors() {
        // X-User-Context 由 tflow-open-feign.FeignConfig.requestInterceptor 从调用方
        // SecurityContextHolder 透传；本端点经 tflow-security-resource-server 的
        // ServiceAuthenticationFilter 解析后写到 SecurityContextHolder，
        // 通过 UserUtils.currentUserId() 取 userId。
        List<com.tflow.app.mfa.server.dto.Factor> local = factorService.listBoundFactors(UserUtils.currentUserId());
        return Result.ok(local.stream().map(SysMfaInternalController::toClient).collect(Collectors.toList()));
    }

    @Override
    public Result<EnrollResponse> enroll(EnrollRequest request) {
        com.tflow.app.mfa.server.dto.EnrollRequest localReq = toLocal(request);
        // userId 从入参取：本端点 (/internal/mfa/factors/enroll) 已在 SecurityConfig 中
        // permitAll，SecurityContextHolder 中无 principal；调用方 (auth-server) 必须显式传入 userId。
        com.tflow.app.mfa.server.dto.EnrollResponse localResp = factorService.enroll(localReq.getUserId(), localReq);
        return Result.ok(toClient(localResp));
    }

    @Override
    public Result<Factor> verifyAndActivate(EnrollVerifyRequest request) {
        com.tflow.app.mfa.server.dto.EnrollVerifyRequest localReq = toLocal(request);
        com.tflow.app.mfa.server.dto.Factor local = factorService.verifyAndActivate(UserUtils.currentUserId(), localReq);
        return Result.ok(toClient(local));
    }

    @Override
    public Result<Factor> verifyBoundTotp(EnrollVerifyRequest request) {
        com.tflow.app.mfa.server.dto.EnrollVerifyRequest localReq = toLocal(request);
        com.tflow.app.mfa.server.dto.Factor local = factorService.verifyBoundTotp(UserUtils.currentUserId(), localReq);
        return Result.ok(toClient(local));
    }

    // ============================ 转换 ============================

    /**
     * 本地 {@link com.tflow.app.mfa.server.dto.Factor} → 客户端 {@link Factor}。
     * 字段名完全一致，仅类型来自 {@code tflow-mfa-client} 包。
     */
    private static Factor toClient(com.tflow.app.mfa.server.dto.Factor local) {
        if (local == null) {
            return null;
        }
        Factor f = new Factor();
        f.setId(local.getId());
        f.setFactorType(toClient(local.getFactorType()));
        f.setStatus(toClient(local.getStatus()));
        return f;
    }

    /**
     * 本地 {@link com.tflow.app.mfa.server.dto.EnrollResponse} → 客户端 {@link EnrollResponse}。
     * 字段名一致（{@code factorId/factorType/target/secret/otpauthUri/devCode}）；
     * 仅 {@code factorType} 枚举走 {@code tflow-mfa-client} 版本。
     */
    private static EnrollResponse toClient(com.tflow.app.mfa.server.dto.EnrollResponse local) {
        if (local == null) {
            return null;
        }
        EnrollResponse r = new EnrollResponse();
        r.setFactorId(local.getFactorId());
        r.setFactorType(toClient(local.getFactorType()));
        r.setTarget(local.getTarget());
        r.setSecret(local.getSecret());
        r.setOtpauthUri(local.getOtpauthUri());
        r.setDevCode(local.getDevCode());
        return r;
    }

    private static FactorType toClient(com.tflow.app.mfa.server.dto.FactorType local) {
        if (local == null) {
            return null;
        }
        return FactorType.valueOf(local.name());
    }

    private static FactorStatus toClient(com.tflow.app.mfa.server.dto.FactorStatus local) {
        if (local == null) {
            return null;
        }
        return FactorStatus.of(local.code());
    }

    /**
     * 客户端 {@link EnrollVerifyRequest} → 本地
     * {@link com.tflow.app.mfa.server.dto.EnrollVerifyRequest}（字段名一致）。
     */
    private static com.tflow.app.mfa.server.dto.EnrollVerifyRequest toLocal(EnrollVerifyRequest client) {
        com.tflow.app.mfa.server.dto.EnrollVerifyRequest local = new com.tflow.app.mfa.server.dto.EnrollVerifyRequest();
        local.setFactorId(client.getFactorId());
        local.setCode(client.getCode());
        local.setEnroll(client.isEnroll());
        return local;
    }

    /**
     * 客户端 {@link EnrollRequest} → 本地
     * {@link com.tflow.app.mfa.server.dto.EnrollRequest}（{@code userId/type/target} 字段名一致）。
     */
    private static com.tflow.app.mfa.server.dto.EnrollRequest toLocal(EnrollRequest client) {
        com.tflow.app.mfa.server.dto.EnrollRequest local = new com.tflow.app.mfa.server.dto.EnrollRequest();
        local.setUserId(UserUtils.currentUserId());
        local.setType(toLocal(client.getType()));
        local.setTarget(client.getTarget());
        return local;
    }

    private static com.tflow.app.mfa.server.dto.FactorType toLocal(FactorType client) {
        if (client == null) {
            return null;
        }
        return com.tflow.app.mfa.server.dto.FactorType.valueOf(client.name());
    }
}