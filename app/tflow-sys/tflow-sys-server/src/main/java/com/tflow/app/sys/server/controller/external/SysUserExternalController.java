package com.tflow.app.sys.server.controller.external;

import com.tflow.app.sys.api.dto.CandidateSelector;
import com.tflow.app.sys.api.dto.UserCodes;
import com.tflow.app.sys.api.dto.UserInfo;
import com.tflow.app.sys.api.dto.UserSummary;
import com.tflow.app.sys.api.feign.UserFeignClient;
import com.tflow.app.sys.api.feign.external.ExternalUserFeignClient;
import com.tflow.app.sys.server.entity.SysmUser;
import com.tflow.app.sys.server.service.SysmUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 用户信息内部接口 —— 供其它模块的 {@link UserFeignClient} 调用。
 *
 * <p>数据源是新版人事表 {@code user}（{@link SysmUser}）。老的 {@code sys_user}
 * 已经不再有实体，登录账号也统一落在 {@code user} 表。
 */
@RestController
@RequestMapping("/external/sys-server/user")
@RequiredArgsConstructor
public class SysUserExternalController implements ExternalUserFeignClient {

    private final SysmUserService userService;

    @Override
    public UserInfo getByUsername(Long tenantId, String username) {
        return null;
    }

    @Override
    public UserInfo getById(Long id) {
        return userService.getUserById(id);
    }

    @Override
    public UserCodes getCodesById(Long tenantId, Long id) {
        return null;
    }

    @Override
    public List<String> resolveCandidates(List<CandidateSelector> selectors) {
        return List.of();
    }

    @Override
    public List<UserSummary> searchUsers(String keyword, int limit) {
        return List.of();
    }
}
