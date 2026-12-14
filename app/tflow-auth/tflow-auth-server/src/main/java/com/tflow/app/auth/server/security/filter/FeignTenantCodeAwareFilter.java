package com.tflow.app.auth.server.security.filter;

import com.tflow.app.auth.server.context.FeignTenantContextHolder;
import com.tflow.app.auth.server.entity.SysmTenant;
import com.tflow.app.auth.server.service.SysmTenantService;
import com.tflow.function.common.constant.TokenConstants;
import com.tflow.function.common.context.TenantContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@RequiredArgsConstructor
public class FeignTenantCodeAwareFilter extends OncePerRequestFilter {

    private final SysmTenantService tenantService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {

        String tenantCode = request.getHeader(TokenConstants.FEIGN_TENANT_CODE_HEADER_NAME);
        if (!StringUtils.hasText(tenantCode)) {
            filterChain.doFilter(request, response);
            return;
        }

        SysmTenant tenant = tenantService.getByCode(tenantCode);
        if (tenant != null && tenant.getStatus() == 1) {
            FeignTenantContextHolder.setTenantId(tenant.getId());
            FeignTenantContextHolder.setTenantCode(tenantCode);
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            FeignTenantContextHolder.clear();
        }
    }
}