package com.tflow.app.sys.server.controller.internal;

import com.tflow.app.sys.api.dto.CandidateSelector;
import com.tflow.app.sys.api.dto.UserCodes;
import com.tflow.app.sys.api.dto.UserInfo;
import com.tflow.app.sys.api.dto.UserSummary;
import com.tflow.app.sys.api.feign.UserFeignClient;
import com.tflow.app.sys.server.entity.SysmUser;
import com.tflow.app.sys.server.service.SysmUserService;
import com.tflow.app.sys.server.support.UserRedundantRefresher;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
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
@RequestMapping("/internal/user")
@RequiredArgsConstructor
public class SysUserInternalController implements UserFeignClient {

    private final SysmUserService userService;
    private final UserRedundantRefresher redundantRefresher;

    @Override
    public UserInfo getByUsername(Long tenantId, String username) {
        return userService.getUserByUsername(tenantId, username);
    }

    @Override
    public UserInfo getById(Long id) {
        return userService.getUserById(id);
    }

    @Override
    public UserCodes getCodesById(Long tenantId, Long id) {
        return userService.getUserCodes(tenantId, id);
    }

    @Override
    public List<String> resolveCandidates(List<CandidateSelector> selectors) {
        return userService.resolveCandidates(selectors);
    }

    @Override
    public List<UserSummary> searchUsers(String keyword, int limit) {
        return userService.searchUsers(keyword, limit);
    }

}
