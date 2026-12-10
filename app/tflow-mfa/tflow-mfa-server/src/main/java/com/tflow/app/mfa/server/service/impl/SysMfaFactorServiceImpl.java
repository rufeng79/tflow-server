package com.tflow.app.mfa.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.mfa.server.crypto.TotpCodeVerifier;
import com.tflow.app.mfa.server.crypto.TotpSecretCipher;
import com.tflow.app.mfa.server.dto.EnrollRequest;
import com.tflow.app.mfa.server.dto.EnrollResponse;
import com.tflow.app.mfa.server.dto.EnrollVerifyRequest;
import com.tflow.app.mfa.server.dto.Factor;
import com.tflow.app.mfa.server.dto.FactorStatus;
import com.tflow.app.mfa.server.dto.FactorType;
import com.tflow.app.mfa.server.dto.UnbindRequest;
import com.tflow.app.mfa.server.dto.UnbindResponse;
import com.tflow.app.mfa.server.dto.UnbindSendCodeRequest;
import com.tflow.app.mfa.server.dto.UnbindSendCodeResponse;
import com.tflow.app.mfa.server.entity.SysMfaAuditLog;
import com.tflow.app.mfa.server.entity.SysMfaFactor;
import com.tflow.app.mfa.server.mapper.SysMfaAuditLogMapper;
import com.tflow.app.mfa.server.mapper.SysMfaFactorMapper;
import com.tflow.app.mfa.server.notify.EmailCodeSender;
import com.tflow.app.mfa.server.notify.SmsCodeSender;
import com.tflow.app.mfa.server.service.SysMfaFactorService;
import com.tflow.app.mfa.server.store.EnrollmentCodeStore;
import com.tflow.app.sys.api.dto.UserInfo;
import com.tflow.app.sys.api.dto.UserSummary;
import com.tflow.app.sys.api.feign.UserFeignClient;
import com.tflow.web.exception.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Date;
import java.util.List;

/**
 * {@link SysMfaFactorService} 实现，对应 {@code API.md §14} 五个端点。
 *
 * <p>关键不变量：
 * <ul>
 *     <li>同一用户同一类型最多一条 {@code status=1}（{@link FactorStatus#BOUND}）记录</li>
 *     <li>发起新的 {@code enroll} 会清掉该类型历史 {@code status=2}（{@link FactorStatus#PENDING}）孤儿记录</li>
 *     <li>{@code unbind} 物理删除，不留审计软行（解绑失败无副作用）</li>
 *     <li>{@code mock.enabled=true} 时，{@code enroll / unbind send-code} 在响应中返回 {@code devCode}；
 *         <b>仅 EMAIL/PHONE 类型</b>在校验阶段接受任意 6 位数字；TOTP 类型始终走真实 RFC 6238
 *         校验（{@link TotpCodeVerifier} + {@code sign_count} 反重放 CAS），不受 {@code mock}
 *         开关影响</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysMfaFactorServiceImpl
        extends ServiceImpl<SysMfaFactorMapper, SysMfaFactor>
        implements SysMfaFactorService {

    private final UserFeignClient userFeignClient;
    private final TotpSecretCipher totpSecretCipher;
    private final TotpCodeVerifier totpCodeVerifier;
    private final EmailCodeSender emailCodeSender;
    private final SmsCodeSender smsCodeSender;
    private final EnrollmentCodeStore enrollmentCodeStore;
    private final SysMfaAuditLogMapper auditLogMapper;
    private final SecureRandom random = new SecureRandom();

    @Value("${mfa.totp.issuer:tflow}")
    private String totpIssuer;

    @Value("${mfa.enroll.code-ttl-seconds:300}")
    private long enrollCodeTtlSeconds;

    @Value("${mfa.mock.enabled:true}")
    private boolean mockEnabled;

    // ================================================================
    // §14.1 list
    // ================================================================

    @Override
    public List<Factor> listBoundFactors(Long userId) {
        LambdaQueryWrapper<SysMfaFactor> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysMfaFactor::getUserId, userId)
                .eq(SysMfaFactor::getStatus, FactorStatus.BOUND.code())
                .orderByAsc(SysMfaFactor::getId);
        return baseMapper.selectList(wrapper).stream()
                .map(Factor::from)
                .toList();
    }

    // ================================================================
    // §14.2 enroll
    // ================================================================

    @Override
    @Transactional
    public EnrollResponse enroll(Long userId, EnrollRequest request) {
        FactorType type = request.getType();
        if (type == null) {
            throw new BizException("MFA-TYPE-INVALID", "mfa.factor.type.unsupported");
        }

        // 清理该类型历史「待激活 (status=2)」孤儿记录，避免残留
        clearPendingByType(userId, type);

        EnrollResponse resp = new EnrollResponse();
        switch (type) {
            case TOTP -> {
                String secret = totpSecretCipher.generateSecret();
                SysMfaFactor entity = newRow(userId, FactorType.TOTP, "Authenticator");
                entity.setTotpSecretEnc(totpSecretCipher.encrypt(secret));
                baseMapper.insert(entity);

                resp.setFactorId(entity.getId());
                resp.setFactorType(FactorType.TOTP);
                resp.setTarget("Authenticator");
                resp.setSecret(secret);
                resp.setOtpauthUri(buildOtpAuthUri(userId, secret));
            }
            case EMAIL -> {
                String target = resolveTarget(userId, request.getTarget(), /* fallbackToEmail */ true, null);
                SysMfaFactor entity = newRow(userId, FactorType.EMAIL, "邮箱验证码");
                entity.setDestination(target);
                baseMapper.insert(entity);

                String code = generateNumericCode(6);
                enrollmentCodeStore.put(entity.getId(), code);

                resp.setFactorId(entity.getId());
                resp.setFactorType(FactorType.EMAIL);
                resp.setTarget(target);
                if (mockEnabled) {
                    resp.setDevCode(code);
                } else {
                    emailCodeSender.send(target, code, enrollCodeTtlSeconds);
                }
            }
            case PHONE -> {
                String target = resolveTarget(userId, request.getTarget(), /* fallbackToEmail */ false, null);
                SysMfaFactor entity = newRow(userId, FactorType.PHONE, "短信验证码");
                entity.setDestination(target);
                baseMapper.insert(entity);

                String code = generateNumericCode(6);
                enrollmentCodeStore.put(entity.getId(), code);

                resp.setFactorId(entity.getId());
                resp.setFactorType(FactorType.PHONE);
                resp.setTarget(target);
                if (mockEnabled) {
                    resp.setDevCode(code);
                } else {
                    smsCodeSender.send(target, code, enrollCodeTtlSeconds);
                }
            }
        }
        return resp;
    }

    // ================================================================
    // §14.3 verify & activate
    // ================================================================

    @Override
    @Transactional
    public Factor verifyAndActivate(Long userId, EnrollVerifyRequest request) {
        SysMfaFactor entity = baseMapper.selectById(request.getFactorId());
        if (entity == null || !userId.equals(entity.getUserId())) {
            throw new BizException("MFA-FACTOR-NOT-FOUND", "mfa.factor.not.found");
        }
        if (!Integer.valueOf(FactorStatus.PENDING.code()).equals(entity.getStatus())) {
            throw new BizException("MFA-FACTOR-NOT-FOUND", "mfa.factor.not.found.or.active");
        }

        FactorType type = parseType(entity.getFactorType());
        if (type == FactorType.TOTP) {
            // TOTP 始终走真实 RFC 6238 校验 + sign_count 反重放 CAS，
            // 不受 mfa.mock.enabled 控制。
            verifyTotpCode(entity, request.getCode());
        } else if (!mockEnabled) {
            // EMAIL/PHONE 生产：消费 enrollmentCodeStore 中暂存的验证码
            String stored = enrollmentCodeStore.take(entity.getId());
            if (stored == null || !stored.equals(request.getCode())) {
                throw new BizException("MFA-CODE-INVALID", "mfa.code.invalid.or.expired");
            }
        } else {
            // EMAIL/PHONE + mock：仅校验 6 位数字格式（保留现有 dev 体验）
            if (!request.getCode().matches("^\\d{6}$")) {
                throw new BizException("MFA-CODE-INVALID", "mfa.code.format.invalid");
            }
        }

        entity.setStatus(FactorStatus.BOUND.code());
        entity.setEnrolledAt(new Date());
        // TOTP 分支：verifyTotpCode 已通过 CAS 把 sign_count 更新到 matchedCounter，
        // 并同步 entity 内存值；后续 updateById 走 MyBatis-Plus updateFill 自动填 update_by。
        // EMAIL/PHONE 分支：sign_count 保持 0L（N/A）。
        baseMapper.updateById(entity);
        return Factor.from(entity);
    }

    // ================================================================
    // §14.4 unbind send-code
    // ================================================================

    @Override
    public UnbindSendCodeResponse sendUnbindCode(Long userId, UnbindSendCodeRequest request) {
        FactorType type = request.getType();
        if (type == null) {
            throw new BizException("MFA-TYPE-INVALID", "mfa.factor.type.unsupported");
        }
        SysMfaFactor entity = findActiveByType(userId, type);
        if (entity == null) {
            throw new BizException("MFA-FACTOR-NOT-FOUND", "mfa.factor.type.unbound");
        }

        UnbindSendCodeResponse resp = new UnbindSendCodeResponse();
        resp.setFactorType(type);
        if (type == FactorType.TOTP) {
            // TOTP 不真发码：sentTo 为因子 target（即设备名）或默认 "Authenticator"
            resp.setSentTo(entity.getDestination() != null ? entity.getDestination() : "Authenticator");
        } else {
            String target = entity.getDestination();
            resp.setSentTo(target);
            String code = generateNumericCode(6);
            enrollmentCodeStore.put(entity.getId(), code);
            if (mockEnabled) {
                resp.setDevCode(code);
            } else if (type == FactorType.EMAIL) {
                emailCodeSender.send(target, code, enrollCodeTtlSeconds);
            } else if (type == FactorType.PHONE) {
                smsCodeSender.send(target, code, enrollCodeTtlSeconds);
            }
        }
        return resp;
    }

    // ================================================================
    // §14.5 unbind
    // ================================================================

    @Override
    @Transactional
    public UnbindResponse unbind(Long userId, UnbindRequest request) {
        FactorType type = request.getFactorType();
        if (type == null) {
            throw new BizException("MFA-TYPE-INVALID", "mfa.factor.type.unsupported");
        }
        SysMfaFactor entity = findActiveByType(userId, type);
        if (entity == null) {
            throw new BizException("MFA-FACTOR-NOT-FOUND", "mfa.factor.type.unbound");
        }

        if (type == FactorType.TOTP) {
            // TOTP 始终真实校验 + 反重放 CAS（同 verifyAndActivate）。
            // CAS 的 rowCount==0 分支会拒绝「跨端点重放」：
            // 即使攻击者拿到了上一窗口 activate 通过的 6 位码，立即用于 unbind
            // 也会因 sign_count 已 >= matchedCounter 而失败。
            verifyTotpCode(entity, request.getCode());
        } else if (!mockEnabled) {
            String stored = enrollmentCodeStore.take(entity.getId());
            if (stored == null || !stored.equals(request.getCode())) {
                throw new BizException("MFA-CODE-INVALID", "mfa.code.invalid.or.expired");
            }
        } else {
            if (!request.getCode().matches("^\\d{6}$")) {
                throw new BizException("MFA-CODE-INVALID", "mfa.code.format.invalid");
            }
        }

        Long removedId = entity.getId();
        baseMapper.deleteById(removedId);

        UnbindResponse resp = new UnbindResponse();
        resp.setFactorType(type);
        resp.setRemovedId(removedId);
        return resp;
    }

    // ================================================================
    // 管理员解绑（用户管理 → 更多 → 解绑 MFA）
    // ================================================================

    @Override
    @Transactional
    public int unbindAllForUser(Long userId) {
        LambdaQueryWrapper<SysMfaFactor> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysMfaFactor::getUserId, userId);
        List<SysMfaFactor> factors = baseMapper.selectList(wrapper);
        if (factors.isEmpty()) {
            return 0;
        }

        // 连待激活的 PENDING 行一起清掉，避免残留旧 secret 被再次激活
        baseMapper.delete(wrapper);

        for (SysMfaFactor factor : factors) {
            writeUnbindAudit(userId, factor);
        }
        return factors.size();
    }

    @Override
    @Transactional
    public int unbindFactorForUser(Long userId, Long factorId) {
        LambdaQueryWrapper<SysMfaFactor> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysMfaFactor::getId, factorId)
                .eq(SysMfaFactor::getUserId, userId);
        SysMfaFactor factor = baseMapper.selectOne(wrapper);
        if (factor == null) {
            return 0;
        }

        baseMapper.deleteById(factorId);
        writeUnbindAudit(userId, factor);
        return 1;
    }

    private void writeUnbindAudit(Long userId, SysMfaFactor factor) {
        SysMfaAuditLog auditLog = new SysMfaAuditLog();
        auditLog.setUserId(userId);
        auditLog.setFactorId(factor.getId());
        auditLog.setFactorType(factor.getFactorType());
        auditLog.setFactorName(factor.getFactorName());
        auditLog.setAction(SysMfaAuditLog.ACTION_UNBIND);
        auditLog.setOutcome(SysMfaAuditLog.OUTCOME_SUCCESS);
        auditLogMapper.insert(auditLog);
    }

    // ================================================================
    // §14.6 verifyBoundTotp — 已绑定 TOTP 二次校验（auth-server 联动）
    // ================================================================

    @Override
    @Transactional
    public Factor verifyBoundTotp(Long userId, EnrollVerifyRequest request) {
        SysMfaFactor entity = baseMapper.selectById(request.getFactorId());
        if (entity == null
                || !userId.equals(entity.getUserId())
                || !FactorType.TOTP.name().equals(entity.getFactorType())
                || !Integer.valueOf(FactorStatus.BOUND.code()).equals(entity.getStatus())) {
            throw new BizException("MFA-FACTOR-NOT-FOUND", "mfa.factor.not.found.or.unbound");
        }
        // 复用 verifyTotpCode（含 sign_count 反重放 CAS），status 不切换；
        // CAS bump sign_count 后 baseMapper.updateById 不会重复写 status 等字段
        // —— 此处只走 verifyTotpCode 内部的 update(entity, cas)，不动其他字段。
        verifyTotpCode(entity, request.getCode());
        return Factor.from(entity);
    }

    // ================================================================
    // 工具方法
    // ================================================================

    /**
     * TOTP 真实校验 + {@code sign_count} 反重放 CAS。
     *
     * <p>流程：
     * <ol>
     *     <li>解密 {@code entity.totpSecretEnc} → Base32 明文密钥</li>
     *     <li>{@link TotpCodeVerifier#verifyAndGetCounter}：若通过，返回命中窗口的 counter（±1 范围内）；
     *         否则返回 -1L</li>
     *     <li>CAS UPDATE：{@code UPDATE ... SET sign_count = #{matched} WHERE id = #{id}
     *         AND (sign_count IS NULL OR sign_count < #{matched})}，{@code rowCount==0}
     *         表示并发 / 重放（同窗口内已被消费）→ 抛 {@code MFA-CODE-INVALID}</li>
     *     <li>成功后把 {@code entity.signCount} 同步到内存，便于后续 {@code updateById} 走
     *         MyBatis-Plus {@code updateFill} 自动填 {@code update_by} / {@code update_time}</li>
     * </ol>
     *
     * <p>调用方需保证 {@code entity} 已是当前 user 的 PENDING / BOUND 行（PENDING 在 enroll 验证、
     * BOUND 在 unbind 验证）。{@code @Transactional} + CAS 谓词共同保证跨端点重放被阻止。
     *
     * @param entity   已加载的因子行（成功后会更新 {@code signCount} 字段）
     * @param userCode 用户提交的 6 位数字字符串
     * @throws BizException 任何失败都抛 {@code MFA-CODE-INVALID}
     */
    // package-private so {@link #verifyBoundTotp} can reuse it
    void verifyTotpCode(SysMfaFactor entity, String userCode) {
        if (entity.getTotpSecretEnc() == null) {
            // 构造上不可能（只有 TOTP 行有 totpSecretEnc），但显式抛业务异常而非 NPE
            throw new BizException("MFA-CODE-INVALID", "mfa.totp.secret.missing");
        }
        String base32Secret;
        try {
            base32Secret = totpSecretCipher.decrypt(entity.getTotpSecretEnc());
        } catch (Exception ex) {
            log.warn("[MFA] totp_secret_decrypt_failed factorId={}", entity.getId(), ex);
            throw new BizException("MFA-CODE-INVALID", "mfa.code.invalid.or.expired");
        }

        long matched = totpCodeVerifier.verifyAndGetCounter(base32Secret, userCode);
        if (matched < 0L) {
            throw new BizException("MFA-CODE-INVALID", "mfa.code.invalid.or.expired");
        }

        // CAS：仅在 sign_count 尚未推进到 matchedCounter 时才写入新值。
        // 三种合法场景：(1) signCount 为 null (2) signCount == 0L 未使用 (3) signCount < matched
        // 三种非法场景：(1) 并发同窗口已被消费 (2) 跨端点重放 (3) 时钟回拨
        entity.setSignCount(matched);
        LambdaUpdateWrapper<SysMfaFactor> cas = new LambdaUpdateWrapper<SysMfaFactor>()
                .eq(SysMfaFactor::getId, entity.getId())
                .and(true, w -> w.isNull(SysMfaFactor::getSignCount)
                        .or().lt(SysMfaFactor::getSignCount, matched));
        int rows = baseMapper.update(entity, cas);
        if (rows == 0) {
            // 回滚内存里的 signCount 修改，避免后续 updateById 把它写回
            log.info("[MFA] totp_replay factorId={} matchedCounter={}", entity.getId(), matched);
            throw new BizException("MFA-CODE-INVALID", "mfa.code.invalid.or.expired");
        }
    }

    private void clearPendingByType(Long userId, FactorType type) {
        LambdaQueryWrapper<SysMfaFactor> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysMfaFactor::getUserId, userId)
                .eq(SysMfaFactor::getFactorType, type.name())
                .eq(SysMfaFactor::getStatus, FactorStatus.PENDING.code());
        baseMapper.delete(wrapper);
    }

    private SysMfaFactor findActiveByType(Long userId, FactorType type) {
        LambdaQueryWrapper<SysMfaFactor> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysMfaFactor::getUserId, userId)
                .eq(SysMfaFactor::getFactorType, type.name())
                .eq(SysMfaFactor::getStatus, FactorStatus.BOUND.code());
        return baseMapper.selectOne(wrapper);
    }

    private SysMfaFactor newRow(Long userId, FactorType type, String defaultName) {
        SysMfaFactor entity = new SysMfaFactor();
        entity.setUserId(userId);
        entity.setFactorType(type.name());
        entity.setFactorName(defaultName);
        entity.setStatus(FactorStatus.PENDING.code());
        entity.setSignCount(0L);
        return entity;
    }

    /**
     * 解析目标邮箱 / 手机号：
     * <ul>
     *     <li>EMAIL：优先用 {@code request.target}，否则回退到当前用户 {@code sys_user.email}</li>
     *     <li>PHONE：必须由 {@code request.target} 显式传入（{@code UserSummary} 不含 phone）</li>
     * </ul>
     */
    private String resolveTarget(Long userId, String requestTarget, boolean fallbackToEmail, String fallbackPhone) {
        if (requestTarget != null && !requestTarget.isBlank()) {
            return requestTarget.trim();
        }
        UserInfo user = lookupUser(userId);
        if (fallbackToEmail) {
            if (user.getEmail() == null || user.getEmail().isBlank()) {
                throw new BizException("MFA-TYPE-INVALID", "mfa.email.target.missing");
            }
            return user.getEmail();
        }
        if (fallbackPhone == null) {
            throw new BizException("MFA-TYPE-INVALID", "mfa.phone.target.required");
        }
        return fallbackPhone;
    }

    private UserInfo lookupUser(Long userId) {
        // 调用方链路里 SecurityContextHolder 已有 AuthUser principal，
        // 由 FeignConfig.requestInterceptor 自动识别并填 X-User-Context 头。
        UserInfo user = userFeignClient.getById(userId);
        if (user == null) {
            throw new BizException("MFA-FACTOR-NOT-FOUND", "mfa.user.not.found");
        }
        return user;
    }

    private String generateNumericCode(int digits) {
        int bound = (int) Math.pow(10, digits);
        int value = random.nextInt(bound);
        return String.format("%0" + digits + "d", value);
    }

    private String buildOtpAuthUri(Long userId, String secret) {
        // 同 lookupUser：X-User-Context 由 FeignConfig.requestInterceptor
        // 从 SecurityContextHolder 自动识别填入。
        // 单次调用，避免改前两次 Feign 调用可能因 user 状态变化返回不一致结果的隐患。
        UserInfo user = userFeignClient.getById(userId);
        String username = user != null ? user.getUsername() : "user-" + userId;
        try {
            String label = URLEncoder.encode(totpIssuer + ":" + username, StandardCharsets.UTF_8);
            String issuerParam = URLEncoder.encode(totpIssuer, StandardCharsets.UTF_8);
            return "otpauth://totp/" + label
                    + "?secret=" + secret
                    + "&issuer=" + issuerParam;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to build otpauth URI", e);
        }
    }

    private static FactorType parseType(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return FactorType.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
