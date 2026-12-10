package com.tflow.app.sys.api.fallback;

import com.tflow.app.sys.api.dto.UserDetail;
import com.tflow.app.sys.api.feign.AuthDbUserServiceFeignClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

/**
 * 当 {@code tflow-auth} 不可用时返回 null，
 * 行为与 {@code tflow-auth-db.security.UserService.loadUserByXxx(...)}
 * 在用户不存在时抛 {@code UsernameNotFoundException} 的语义不同 —— 此处选择
 * 返回 null，让上层 {@code FeignUserService} 决定如何处理（抛业务异常或返回 null）。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "service.type", havingValue = "cluster", matchIfMissing = true)
public class AuthDbUserServiceFallbackFactory implements FallbackFactory<AuthDbUserServiceFeignClient> {

    @Override
    public AuthDbUserServiceFeignClient create(Throwable cause) {
        log.warn("AuthDbUserServiceFeignClient fallback triggered: {}", cause.getMessage());
        return new AuthDbUserServiceFeignClient() {
            @Override
            public UserDetail loadById(Long id) {
                return null;
            }

            @Override
            public UserDetail loadByUsername(String username) {
                return null;
            }

            @Override
            public UserDetail loadByEmail(String email) {
                return null;
            }

            @Override
            public UserDetail loadByPhone(String phone) {
                return null;
            }
        };
    }
}