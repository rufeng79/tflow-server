package com.tflow.app.sys.api.feign;

import com.tflow.app.sys.api.dto.PermissionBatchCheckRequest;
import com.tflow.app.sys.api.dto.PermissionCheckRequest;
import com.tflow.app.sys.api.dto.PermissionNode;
import com.tflow.function.common.struct.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;
import java.util.Map;

/**
 * 权限校验的 Feign 端点。
 *
 * <p>目标服务：{@code tflow-sys-server} 暴露的 {@code SysPermissionInternalController}
 * （{@code /internal/permission}）。
 *
 * <p><b>{@code X-User-Context} header：</b>由
 * {@code tflow-open-feign.FeignConfig.requestInterceptor} 从
 * {@code SecurityContextHolder} 自动填充 —— Feign 方法签名不接收此 header，
 * 调用方无需显式透传。
 *
 * <p><b>{@code clientName} 就是 OAuth 的 client_id 字符串：</b>调用方传自己的
 * {@code spring.application.name}（{@code auth-server} / {@code bpm-server} /
 * {@code mfa-server} / {@code sys-server}），由 sys-server 先按
 * {@code sys_oauth_client.client_id} 查出该 client 的主键 id，
 * 再用这个 id 把新表 {@code permission} 的查询限定到本 client 范围
 * （唯一键 {@code (client_id, perm_code)}，同一个权限码在不同 client 下
 * 是不同的行、不同的 id）。调用方因此不需要在配置里维护 client 主键
 * （那会随环境漂移）。
 */
@FeignClient(
        name = "sys-server",
        path = "/internal/permission"
)
public interface PermissionFeignClient {

    @PostMapping("/user/{id}/client/{clientName}/permission/check")
    Result<Boolean> checkPermission(@PathVariable("id") Long userId,
                                    @PathVariable("clientName") String clientName,
                                    @RequestBody @Validated PermissionCheckRequest request);

    @PostMapping("/user/{id}/client/{clientName}/permissions/check-batch")
    Result<Map<String, Boolean>> checkPermissions(@PathVariable("id") Long userId,
                                                  @PathVariable("clientName") String clientName,
                                                  @RequestBody @Validated PermissionBatchCheckRequest request);

    /**
     * 某个用户在某 client 下能看到的菜单树 —— 资源服务器的
     * {@code MenuTreeFilter}（{@code GET /api/{appName}/menus}）调用。
     *
     * <p>用 {@code GET} 而不是 {@code POST}：这是纯读，且路径里已经带全了
     * 「谁 + 哪个 client」，没有需要放进 body 的东西。
     *
     * <p>返回的树由本端点组装好，调用方原样透给前端，不再拆装。
     *
     * @param userId     要取菜单的用户 id
     * @param clientName 调用方自己的 {@code spring.application.name}
     *                   （= OAuth client_id 字符串），用来把菜单限定到本 client
     */
    @GetMapping("/user/{id}/client/{clientName}/menus")
    Result<List<PermissionNode>> getMenus(@PathVariable("id") Long userId,
                                          @PathVariable("clientName") String clientName);
}
