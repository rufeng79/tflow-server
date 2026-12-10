package com.tflow.app.auth.server.security.filter;

import com.tflow.app.auth.server.entity.SysmTenant;
import com.tflow.app.auth.server.service.SysmTenantService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@RequiredArgsConstructor
public class TenantCodeSessionFilter extends OncePerRequestFilter {
    private final SysmTenantService tenantService;
    public static final String SESSION_TENANT_CODE_KEY = "TENANT_CODE";
    public static final String SESSION_TENANT_ID_KEY = "TENANT_ID";
    public static final String FEIGN_SESSION_TENANT_CODE_KEY = "FEIGN_TENANT_CODE";
    public static final String FEIGN_SESSION_TENANT_ID_KEY = "FEIGN_TENANT_ID";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        // session 里面没有，放入 session
        String tenantCode = request.getParameter("tenant_code");
        String feignTenantCode = request.getParameter("feign_tenant_code");
        if (tenantCode != null && !tenantCode.isBlank()) {
            SysmTenant tenant = tenantService.getByCode(tenantCode);
            if (tenant != null && tenant.getStatus() == 1) {
                HttpSession session = request.getSession(true);
                session.setAttribute(SESSION_TENANT_CODE_KEY, tenant.getTenantCode());
                session.setAttribute(SESSION_TENANT_ID_KEY, tenant.getId());
            }
        }

        if (feignTenantCode != null && !feignTenantCode.isBlank()) {
            SysmTenant tenant = tenantService.getByCode(feignTenantCode);
            if (tenant != null && tenant.getStatus() == 1) {
                HttpSession session = request.getSession(true);
                session.setAttribute(FEIGN_SESSION_TENANT_CODE_KEY, tenant.getTenantCode());
                session.setAttribute(FEIGN_SESSION_TENANT_ID_KEY, tenant.getId());
            }
        }

        filterChain.doFilter(request, response);
    }
}