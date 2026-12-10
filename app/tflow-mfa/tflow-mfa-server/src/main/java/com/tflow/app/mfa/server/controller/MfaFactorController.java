package com.tflow.app.mfa.server.controller;

import com.tflow.function.common.security.UserUtils;
import com.tflow.function.common.struct.Result;
import com.tflow.app.mfa.server.dto.AdminUnbindMfaResponse;
import com.tflow.app.mfa.server.dto.EnrollRequest;
import com.tflow.app.mfa.server.dto.EnrollResponse;
import com.tflow.app.mfa.server.dto.EnrollVerifyRequest;
import com.tflow.app.mfa.server.dto.Factor;
import com.tflow.app.mfa.server.dto.UnbindRequest;
import com.tflow.app.mfa.server.dto.UnbindResponse;
import com.tflow.app.mfa.server.dto.UnbindSendCodeRequest;
import com.tflow.app.mfa.server.dto.UnbindSendCodeResponse;
import com.tflow.app.mfa.server.service.SysMfaFactorService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * MFA 因子绑定 / 解绑端点（{@code API.md §14}）。
 *
 * <p>所有端点需鉴权（Bearer token）；通过 {@link UserUtils#currentUserId()} 拿到当前用户 ID。
 * <br>路径前缀：{@code /api/mfa-server}。
 *
 * <p>绑定 / 解绑都是两步式：
 * <ul>
 *     <li>绑定：{@code POST /enroll} → {@code POST /enroll/verify}</li>
 *     <li>解绑：{@code POST /unbind/send-code} → {@code POST /unbind}</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/mfa-server")
@RequiredArgsConstructor
public class MfaFactorController {

    private final SysMfaFactorService factorService;

    /**
     * §14.1 列出当前用户已绑定（{@code status=1}）的因子。
     */
    @GetMapping("/factors")
    public Result<List<Factor>> listFactors() {
        return Result.ok(factorService.listBoundFactors(UserUtils.currentUserId()));
    }

    /**
     * §14.2 发起绑定。
     * <br>TOTP 返回 {@code secret} + {@code otpauthUri}；EMAIL / PHONE 投递 6 位码（mock 环境随响应返回 {@code devCode}）。
     */
    @PostMapping("/enroll")
    public Result<EnrollResponse> enroll(@Valid @RequestBody EnrollRequest request) {
        return Result.ok(factorService.enroll(UserUtils.currentUserId(), request));
    }

    /**
     * §14.3 校验动态码并把因子从 {@code status=2} 切到 {@code status=1}。
     */
    @PostMapping("/enroll/verify")
    public Result<Factor> verifyEnroll(@Valid @RequestBody EnrollVerifyRequest request) {
        return Result.ok(factorService.verifyAndActivate(UserUtils.currentUserId(), request));
    }

    /**
     * §14.4 解绑前发送验证码。
     */
    @PostMapping("/unbind/send-code")
    public Result<UnbindSendCodeResponse> sendUnbindCode(@Valid @RequestBody UnbindSendCodeRequest request) {
        return Result.ok(factorService.sendUnbindCode(UserUtils.currentUserId(), request));
    }

    /**
     * §14.5 校验动态码并物理删除该类型 {@code status=1} 的因子记录。
     */
    @PostMapping("/unbind")
    public Result<UnbindResponse> unbind(@Valid @RequestBody UnbindRequest request) {
        return Result.ok(factorService.unbind(UserUtils.currentUserId(), request));
    }

    /**
     * 管理员查询指定用户已绑定的 MFA 因子 —— 用户管理「更多 → 解绑 MFA」弹框的因子选项。
     *
     * <p>与 §14.1 一样只返回 {@code status=1} 的因子；权限与重置密码一致（{@code mfa:api:update}）。
     */
    @GetMapping("/admin/users/{userId}/factors")
    @PreAuthorize("hasAuthority('mfa:api:update')")
    public Result<List<Factor>> listFactorsByAdmin(@PathVariable Long userId) {
        return Result.ok(factorService.listBoundFactors(userId));
    }

    /**
     * 管理员解绑指定用户的 MFA 因子 —— 用户管理「更多 → 解绑 MFA」。
     *
     * <p>与用户自助解绑不同：管理员不需要动态码，直接删除因子并写审计日志。
     * 传 {@code factorId} 时只解绑弹框中选中的那个因子；不传则保留旧行为，清除全部因子。
     * 权限与重置密码一致（{@code mfa:api:update}）。
     */
    @DeleteMapping("/admin/users/{userId}/factors")
    @PreAuthorize("hasAuthority('mfa:api:update')")
    public Result<AdminUnbindMfaResponse> unbindByAdmin(
            @PathVariable Long userId,
            @RequestParam(value = "factorId", required = false) Long factorId) {
        int removedCount = factorId == null
                ? factorService.unbindAllForUser(userId)
                : factorService.unbindFactorForUser(userId, factorId);
        AdminUnbindMfaResponse response = new AdminUnbindMfaResponse();
        response.setUserId(userId);
        response.setRemovedCount(removedCount);
        return Result.ok(response);
    }
}