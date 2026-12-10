package com.tflow.function.security.resource.filter;


import com.tflow.function.common.context.TenantContextHolder;
import com.tflow.function.common.security.UserUtils;
import com.tflow.function.common.struct.Result;
import com.tflow.function.common.support.TenantSupport;
import com.tflow.function.security.resource.tenant.TenantBlacklist;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

/**
 * 租户上下文 + 商户黑名单的入口过滤器。
 *
 * <p>两件事：
 * <ol>
 *   <li>按 {@code X-Tenant-ID} / 令牌里的租户，把本次请求的租户落到
 *       {@link TenantContextHolder}（平台商户必须显式传，普通商户不能传）</li>
 *   <li><b>校验商户黑名单</b>：被禁用 / 注销 / 删除的商户直接 403，
 *       不管令牌还没过期。判定走 sys-server 的内部接口（{@link TenantBlacklist}），
 *       平台用户不受此限制 —— 他们要能进被停用的商户做善后</li>
 * </ol>
 *
 * <p>校验放在设置上下文之前：被拉黑的商户连后续 Filter / Controller 都不进，
 * 也就不存在「带着旧租户上下文跑了一段业务」的窗口。
 */
@Slf4j
public class TenantAwareFilter extends OncePerRequestFilter {

    private static final String QUERY_TENANT_ID_HEADER_NAME = "X-Tenant-ID";

    /**
     * 被拉黑时返回的业务码 —— 前端据此提示「商户已停用」
     */
    public static final String BLACKLISTED_TENANT_CODE = "TENANT-403";

    private final TenantBlacklist tenantBlacklist;
    private final JsonMapper jsonMapper;

    public TenantAwareFilter(TenantBlacklist tenantBlacklist, JsonMapper jsonMapper) {
        this.tenantBlacklist = tenantBlacklist;
        this.jsonMapper = jsonMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        try {
            String queryTenantId = request.getHeader(QUERY_TENANT_ID_HEADER_NAME);

            // 平台商户用户必须传 tenant id，非平台用户不能传 tenant id
            if (TenantSupport.isPlatformTenant()) {
                if (!StringUtils.hasText(queryTenantId)) {
                    queryTenantId = UserUtils.currentTenantId() + "";
                }
            } else {
                Assert.isTrue(!StringUtils.hasText(queryTenantId), "no tenant id");
            }

            Long tenantId = StringUtils.hasText(queryTenantId)
                    ? Long.valueOf(queryTenantId)
                    : UserUtils.currentTenantId();

            // 平台用户放行：被停用的商户得有人能进去重新启用 / 查数据，
            // 判的是「用户属于哪个商户」，不是「他在看哪个商户的数据」
            if (!TenantSupport.isPlatformTenant() && tenantBlacklist.isBlocked(tenantId)) {
                log.warn("拒绝访问：商户已被禁用或注销，tenantId={}, uri={}", tenantId, request.getRequestURI());
                rejectBlockedTenant(response);
                return;
            }

            if (TenantContextHolder.getTenantId() != null) {
                TenantContextHolder.clear();
            }

            TenantContextHolder.setTenantId(tenantId);

            filterChain.doFilter(request, response);
        } finally {

            TenantContextHolder.clear();
        }
    }

    /**
     * 写 403 + 统一响应体。
     *
     * <p>不用 {@code ResponseUtils.writeJson}：那个方法固定回 200，
     * 而「商户停用」是明确的禁止访问，HTTP 状态也该是 403。
     */
    private void rejectBlockedTenant(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(jsonMapper.writeValueAsString(
                Result.error(BLACKLISTED_TENANT_CODE, "商户已被禁用或注销，请联系平台管理员")));
    }
}
