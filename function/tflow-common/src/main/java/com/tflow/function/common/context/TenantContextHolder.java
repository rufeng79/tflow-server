package com.tflow.function.common.context;

import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

import java.util.function.Function;

/**
 * 当前请求的租户上下文 —— tenant id 由各服务的安全过滤器写入，tenant code 支持懒加载。
 *
 * <p><b>tenant code 为什么要懒加载：</b>很多请求只带得出 tenant id（令牌 / {@code X-Tenant-ID}），
 * 没有 tenant code。用得到 code 的地方（如拼租户回调域名、文件租户目录）此前要求上游显式透传
 * code 头，漏传就是 {@code null}。现在 {@link #getTenantCode()} 在缓存未命中时按当前 tenant id
 * 回查一次并回填，调用方不用再依赖头是否带 code。
 *
 * <p><b>依赖方向：</b>本类在 {@code tflow-common}，不能反向依赖提供 Feign 客户端的
 * {@code tflow-sys-client}。所以解析逻辑做成一个 {@link Function} loader 由上层注册
 * （{@link #setTenantCodeLoader(Function)}），common 只持有回调。
 */
public final class TenantContextHolder {

    private static final ThreadLocal<Long> TENANT_ID_HOLDER = new ThreadLocal<>();
    private static final ThreadLocal<String> TENANT_CODE_HOLDER = new ThreadLocal<>();

    /**
     * tenant id -> tenant code 的解析器，由依赖 sys-client 的模块在启动时注册。
     *
     * <p>{@code volatile} 保证发布可见性；允许注册 {@code null}（测试里隔离用）。
     */
    private static volatile Function<Long, String> tenantCodeLoader;

    private TenantContextHolder() {
    }

    /**
     * 注册 tenant code 解析器。整个进程一份，注册一次即可。
     */
    public static void setTenantCodeLoader(Function<Long, String> loader) {
        tenantCodeLoader = loader;
    }

    public static void setTenantCode(String tenantCode) {
        TENANT_CODE_HOLDER.set(tenantCode);
    }

    /**
     * 取 tenant code：先用本请求已设置 / 已缓存的值；没有则按当前 tenant id 懒加载一次并回填。
     *
     * <p>回填后同一请求内不再重复查询；未注册 loader、没有 tenant id、或查不到时返回 {@code null}
     * （不缓存 {@code null}，避免商户档案补齐后本请求仍拿到旧空值）。
     */
    public static String getTenantCode() {
        String tenantCode = TENANT_CODE_HOLDER.get();
        if (StringUtils.hasText(tenantCode)) {
            return tenantCode;
        }

        Long tenantId = TENANT_ID_HOLDER.get();

        Assert.notNull(tenantCodeLoader != null, "no tenant code loader!");
        Assert.notNull(tenantId != null, "no tenant id!");

        Function<Long, String> loader = tenantCodeLoader;

        String resolved = loader.apply(tenantId);
        Assert.notNull(StringUtils.hasText(resolved), "no tenant id!");

        TENANT_CODE_HOLDER.set(resolved);
        return resolved;
    }

    public static String getTenantCodeDirectly() {
       return TENANT_CODE_HOLDER.get();
    }

    public static void setTenantId(Long tenantId) {
        TENANT_ID_HOLDER.set(tenantId);
    }

    public static Long getTenantId() {
        return TENANT_ID_HOLDER.get();
    }

    public static void clear() {
        TENANT_CODE_HOLDER.remove();
        TENANT_ID_HOLDER.remove();
    }
}
