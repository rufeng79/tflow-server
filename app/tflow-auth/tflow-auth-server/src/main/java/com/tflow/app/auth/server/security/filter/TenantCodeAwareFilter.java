package com.tflow.app.auth.server.security.filter;

import com.tflow.app.auth.server.context.FeignTenantContextHolder;
import com.tflow.app.auth.server.service.SysmTenantService;
import com.tflow.function.common.context.TenantContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

import static com.tflow.app.auth.server.security.filter.TenantCodeSessionFilter.FEIGN_SESSION_TENANT_CODE_KEY;
import static com.tflow.app.auth.server.security.filter.TenantCodeSessionFilter.FEIGN_SESSION_TENANT_ID_KEY;
import static com.tflow.app.auth.server.security.filter.TenantCodeSessionFilter.SESSION_TENANT_CODE_KEY;
import static com.tflow.app.auth.server.security.filter.TenantCodeSessionFilter.SESSION_TENANT_ID_KEY;

@RequiredArgsConstructor
public class TenantCodeAwareFilter extends OncePerRequestFilter {
    private final SysmTenantService tenantService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        // 如果 session 里面有，从 Session 里面取
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(SESSION_TENANT_CODE_KEY) != null) {
            String tenantCode = (String) session.getAttribute(SESSION_TENANT_CODE_KEY);
            Long tenantId = (Long) session.getAttribute(SESSION_TENANT_ID_KEY);

            TenantContextHolder.setTenantCode(tenantCode);
            TenantContextHolder.setTenantId(tenantId);

            String feignTenantCode = (String) session.getAttribute(FEIGN_SESSION_TENANT_CODE_KEY);
            Long feignTenantId = (Long) session.getAttribute(FEIGN_SESSION_TENANT_ID_KEY);

            FeignTenantContextHolder.setTenantCode(feignTenantCode);
            FeignTenantContextHolder.setTenantId(feignTenantId);

            try {
                filterChain.doFilter(request, response);
            } finally {
                TenantContextHolder.clear();
                FeignTenantContextHolder.clear();
            }

            return;
        }

        filterChain.doFilter(request, response);
    }
}