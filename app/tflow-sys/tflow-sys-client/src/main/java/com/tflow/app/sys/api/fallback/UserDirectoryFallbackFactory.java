package com.tflow.app.sys.api.fallback;

import com.tflow.app.sys.api.dto.UserSummary;
import com.tflow.app.sys.api.feign.UserDirectoryFeignClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * 当 {@code tflow-auth} 不可用时返回 null/空列表，
 * 与 {@code SysUserService.getUserById} 返回 null 的旧行为保持一致。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "service.type", havingValue = "cluster", matchIfMissing = true)
public class UserDirectoryFallbackFactory implements FallbackFactory<UserDirectoryFeignClient> {

    @Override
    public UserDirectoryFeignClient create(Throwable cause) {
        log.warn("UserDirectoryFeignClient fallback triggered: {}", cause.getMessage());
        return new UserDirectoryFeignClient() {
            @Override
            public UserSummary getUser(Long id) {
                return null;
            }

            @Override
            public UserSummary getUserByUsername(String username) {
                return null;
            }

            @Override
            public List<UserSummary> getBatch(List<Long> ids) {
                return Collections.emptyList();
            }
        };
    }
}