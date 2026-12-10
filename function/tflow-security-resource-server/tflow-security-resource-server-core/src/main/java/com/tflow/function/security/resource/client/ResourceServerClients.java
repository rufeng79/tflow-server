package com.tflow.function.security.resource.client;

import com.tflow.app.auth.api.feign.AuthServerLogoutFeignClient;
import com.tflow.app.sys.api.feign.DataPermFeignClient;
import com.tflow.app.sys.api.feign.DeptFeignClient;
import com.tflow.app.sys.api.feign.PermissionFeignClient;
import com.tflow.app.sys.api.feign.TenantFeignClient;
import com.tflow.app.sys.api.feign.UserFeignClient;

/**
 * 资源服务器要用的 Feign 客户端集合 —— 由各资源服务器模块自己注册一个 Bean。
 *
 * <p><b>为什么需要这层间接：</b>内部模块和外部模块的鉴权逻辑一模一样，
 * 差别只在「调 sys-server 的哪个入口」。外部模块的 {@code ExternalUserFeignClient} 等
 * 继承了内部接口，只是换了个 {@code url} + {@code path} 前缀（{@code /external/sys-server/...}），
 * 所以公共代码只依赖父接口，由各模块在注册 Bean 时决定塞哪一份实现进来。
 *
 * <p><b>不直接在 {@code @Bean} 方法签名里写父接口：</b>同一个进程里两套实现都存在
 * （{@code @EnableFeignClients("com.tflow")} 会把它们都扫进来），按类型注入只能拿到
 * {@code primary = true} 的那个，那是 Feign 的默认值，跟调用方的意图无关。
 */
public record ResourceServerClients(
        AuthServerLogoutFeignClient authServerLogout,
        PermissionFeignClient permission,
        UserFeignClient user,
        TenantFeignClient tenant,
        DataPermFeignClient dataPerm,
        DeptFeignClient dept) {
}
