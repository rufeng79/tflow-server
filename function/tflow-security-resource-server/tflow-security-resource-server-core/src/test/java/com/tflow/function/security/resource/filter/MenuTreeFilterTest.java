package com.tflow.function.security.resource.filter;

import com.tflow.app.sys.api.dto.PermissionBatchCheckRequest;
import com.tflow.app.sys.api.dto.PermissionCheckRequest;
import com.tflow.app.sys.api.dto.PermissionNode;
import com.tflow.app.sys.api.feign.PermissionFeignClient;
import com.tflow.function.common.security.authentication.UsernameAuthentication;
import com.tflow.function.common.security.entity.AuthUser;
import com.tflow.function.common.struct.Result;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 菜单树端点（{@code GET /api/{appName}/menus}）在过滤器上的表现
 */
class MenuTreeFilterTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private static final String APP_NAME = "sys-server";

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("已登录：把 Feign 取回的菜单树原样写回，clientName 传本应用名")
    void returnsMenuTreeOfCurrentUser() throws Exception {
        authenticate(7L, 1L);
        AtomicLong requestedUser = new AtomicLong();
        AtomicReference<String> requestedClient = new AtomicReference<>();

        MockHttpServletResponse response = doFilter(get("/api/sys-server/menus"), new StubFeignClient() {
            @Override
            public Result<List<PermissionNode>> getMenus(Long userId, String clientName) {
                requestedUser.set(userId);
                requestedClient.set(clientName);
                return Result.ok(List.of(node("流程管理", "flow")));
            }
        });

        assertEquals(200, response.getStatus());
        assertEquals(7L, requestedUser.get());
        assertEquals(APP_NAME, requestedClient.get());
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertTrue(body.contains("流程管理"), body);
        assertTrue(body.contains("\"success\":true"), body);
    }

    @Test
    @DisplayName("未登录：401，且不发 Feign 请求")
    void rejectsAnonymous() throws Exception {
        AtomicLong requestedUser = new AtomicLong(-1L);

        MockHttpServletResponse response = doFilter(get("/api/sys-server/menus"), new StubFeignClient() {
            @Override
            public Result<List<PermissionNode>> getMenus(Long userId, String clientName) {
                requestedUser.set(userId);
                return Result.ok(List.of());
            }
        });

        assertEquals(401, response.getStatus());
        assertEquals(-1L, requestedUser.get(), "未登录不该打到 sys-server");
    }

    @Test
    @DisplayName("不是本应用名下的 menus：放行给后面的链路")
    void ignoresOtherAppsPath() throws Exception {
        authenticate(7L, 1L);
        AtomicReference<Boolean> passed = new AtomicReference<>(false);

        MockHttpServletResponse response = doFilter(get("/api/bpm-server/menus"), new StubFeignClient(), () -> passed.set(true));

        assertEquals(200, response.getStatus());
        assertTrue(passed.get(), "路径不匹配时应继续走 filter chain");
        assertEquals("", response.getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("Feign 挂了：返回 error 结构而不是把异常抛出去")
    void degradesWhenFeignFails() throws Exception {
        authenticate(7L, 1L);

        MockHttpServletResponse response = doFilter(get("/api/sys-server/menus"), new StubFeignClient() {
            @Override
            public Result<List<PermissionNode>> getMenus(Long userId, String clientName) {
                throw new IllegalStateException("sys-server 不可用");
            }
        });

        assertEquals(200, response.getStatus());
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertTrue(body.contains("\"success\":false"), body);
        assertTrue(body.contains("菜单服务暂不可用"), body);
    }

    private MockHttpServletResponse doFilter(MockHttpServletRequest request, PermissionFeignClient feignClient) throws Exception {
        return doFilter(request, feignClient, () -> {
        });
    }

    private MockHttpServletResponse doFilter(MockHttpServletRequest request,
                                             PermissionFeignClient feignClient,
                                             Runnable chain) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new MenuTreeFilter(APP_NAME, JSON_MAPPER, feignClient).doFilter(request, response, (req, res) -> chain.run());
        return response;
    }

    private MockHttpServletRequest get(String path) {
        return new MockHttpServletRequest("GET", path);
    }

    private void authenticate(Long userId, Long tenantId) {
        AuthUser user = new AuthUser(tenantId, userId, "u" + userId, null, Set.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernameAuthentication(user));
    }

    private PermissionNode node(String name, String path) {
        PermissionNode node = new PermissionNode();
        node.setPermName(name);
        node.setPath(path);
        return node;
    }

    /**
     * 只关心 {@code getMenus}，另外两个方法用不到 —— 给个空实现免得每条用例都写一遍。
     */
    private static class StubFeignClient implements PermissionFeignClient {

        @Override
        public Result<Boolean> checkPermission(Long userId, String clientName, PermissionCheckRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<Map<String, Boolean>> checkPermissions(Long userId, String clientName, PermissionBatchCheckRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<List<PermissionNode>> getMenus(Long userId, String clientName) {
            return Result.ok(List.of());
        }
    }
}
