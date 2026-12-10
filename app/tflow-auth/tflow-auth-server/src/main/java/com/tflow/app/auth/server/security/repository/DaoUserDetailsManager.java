package com.tflow.app.auth.server.security.repository;

import com.tflow.function.common.context.TenantContextHolder;
import com.tflow.app.sys.api.dto.UserCodes;
import com.tflow.app.sys.api.dto.UserInfo;
import com.tflow.app.sys.api.feign.UserFeignClient;
import com.tflow.function.common.security.entity.AuthUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.List;


public class DaoUserDetailsManager implements UserDetailsService {

    @Autowired
    private UserFeignClient userFeignClient;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Long tenantId = TenantContextHolder.getTenantId();
        UserInfo userInfo = userFeignClient.getByUsername(tenantId, username);
        AuthUser authUser = new AuthUser(userInfo.getTenantId(), userInfo.getId(), userInfo.getUsername(),
                userInfo.getPassword(), List.of(), userInfo.getCompanyId(), userInfo.getSubsidiaryId(),
                userInfo.getDeptId());
        // 当前岗位的职务 / 角色编码 —— 放进 JWT，业务侧按它圈候选人、算数据权限
        UserCodes codes = userFeignClient.getCodesById(tenantId, userInfo.getId());
        if (codes != null) {
            authUser.setPositionId(codes.getPositionId());
            authUser.setPositionLevel(codes.getPositionLevel());
            authUser.setPostRoleCodes(codes.getPostRoleCodes());
            authUser.setUserRoleCodes(codes.getUserRoleCodes());
            authUser.setTopDeptId(codes.getTopDeptId());
        }
        return authUser;
    }
}
