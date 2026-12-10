package com.tflow.app.mfa.server.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.tflow.app.mfa.server.dto.EnrollRequest;
import com.tflow.app.mfa.server.dto.EnrollResponse;
import com.tflow.app.mfa.server.dto.EnrollVerifyRequest;
import com.tflow.app.mfa.server.dto.Factor;
import com.tflow.app.mfa.server.dto.FactorType;
import com.tflow.app.mfa.server.dto.UnbindRequest;
import com.tflow.app.mfa.server.dto.UnbindResponse;
import com.tflow.app.mfa.server.dto.UnbindSendCodeRequest;
import com.tflow.app.mfa.server.dto.UnbindSendCodeResponse;
import com.tflow.app.mfa.server.entity.SysMfaFactor;

import java.util.List;

/**
 * 用户 MFA 因子绑定管理（{@code API.md §14}）。
 *
 * <p>五个核心方法对应五个 HTTP 端点：
 * <ul>
 *     <li>{@link #listBoundFactors(Long)} → §14.1 {@code GET /api/mfa-server/factors}</li>
 *     <li>{@link #enroll(Long, EnrollRequest)} → §14.2 {@code POST /api/mfa-server/enroll}</li>
 *     <li>{@link #verifyAndActivate(Long, EnrollVerifyRequest)} → §14.3 {@code POST /api/mfa-server/enroll/verify}</li>
 *     <li>{@link #sendUnbindCode(Long, UnbindSendCodeRequest)} → §14.4 {@code POST /api/mfa-server/unbind/send-code}</li>
 *     <li>{@link #unbind(Long, UnbindRequest)} → §14.5 {@code POST /api/mfa-server/unbind}</li>
 * </ul>
 */
public interface SysMfaFactorService extends IService<SysMfaFactor> {

    /**
     * 列出当前用户已绑定（{@code status=1}）的 MFA 因子。
     */
    List<Factor> listBoundFactors(Long userId);

    /**
     * 发起绑定：插入 {@code status=2}（待激活）记录；TOTP 生成 Base32 secret 与 otpauth URI；
     * EMAIL / PHONE 投递 6 位码；同类型历史 {@code status=2} 记录会被清掉。
     */
    EnrollResponse enroll(Long userId, EnrollRequest request);

    /**
     * 校验动态码并把因子从 {@code status=2} 切到 {@code status=1}，写入 {@code enrolledAt}。
     */
    Factor verifyAndActivate(Long userId, EnrollVerifyRequest request);

    /**
     * 解绑前发送验证码：TOTP 不真发码；EMAIL / PHONE 投递 6 位码；返回投递目标与（mock 环境下）{@code devCode}。
     */
    UnbindSendCodeResponse sendUnbindCode(Long userId, UnbindSendCodeRequest request);

    /**
     * 校验动态码并物理删除该类型 {@code status=1} 的因子记录。
     */
    UnbindResponse unbind(Long userId, UnbindRequest request);

    /**
     * 管理员解绑指定用户的全部 MFA 因子 —— 不需要动态码。
     *
     * <p>用于「用户管理 → 更多 → 解绑 MFA」：管理员确认后直接清除目标用户的所有因子
     * （含待激活的 PENDING 行），并为每条被删除的因子写一条 UNBIND 审计日志。
     *
     * @return 实际删除的因子数量；0 表示该用户没有绑定任何 MFA
     */
    int unbindAllForUser(Long userId);

    /**
     * 管理员解绑指定用户的单个 MFA 因子 —— 「用户管理 → 更多 → 解绑 MFA」弹框选中某个因子后调用。
     *
     * <p>不需要动态码，直接删除该因子并写一条 UNBIND 审计日志。
     *
     * @return 1 表示已删除；0 表示因子不存在或不属于该用户
     */
    int unbindFactorForUser(Long userId, Long factorId);

    /**
     * 已绑定（{@code status=1}）TOTP 因子的二次校验 — 不切换 status，只 bump {@code sign_count}。
     *
     * <p>专为 auth-server 端的「已绑定用户进入 /api/auth-server/oauth2/authorize 时需要重新敲一次码」
     * 场景设计。流程：按 {@code factorId} 直接加载该行（必须 {@code status=1} + {@code factor_type=TOTP} +
     * {@code userId} 匹配），复用 {@link com.tflow.app.mfa.server.service.impl.SysMfaFactorServiceImpl#verifyTotpCode}
     * 私有逻辑（TOTP RFC 6238 + {@code sign_count} 反重放 CAS），失败抛 {@code MFA-CODE-INVALID}，
     * 成功返回原 BOUND 因子。
     *
     * <p>本方法不校验当前因子行是否为 BOUND 状态以外的行：调用方需保证传入 {@code factorId}
     * 来自 {@link #listBoundFactors(Long)}。
     *
     * @param userId  当前登录用户 ID
     * @param request {@code factorId}（来自 listBoundFactors）+ 用户提交的 6 位 TOTP 码
     * @return 校验通过后的因子（{@code status} 仍为 BOUND）
     * @throws com.tflow.web.exception.BizException {@code MFA-FACTOR-NOT-FOUND}（行不存在 /
     *         {@code userId} 不匹配 / 不是 TOTP / 不是 BOUND）或 {@code MFA-CODE-INVALID}
     *         （TOTP 码错误 / 重放 / 解密失败）
     */
    Factor verifyBoundTotp(Long userId, EnrollVerifyRequest request);

    /**
     * 工具：解析因子类型对应的数据库 {@code factor_type} 字符串常量。
     */
    static String typeCode(FactorType type) {
        return type.name();
    }
}
