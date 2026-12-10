package com.tflow.function.security.resource.filter;

import com.tflow.function.common.constant.TokenConstants;
import com.tflow.function.common.context.TenantContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@RequiredArgsConstructor
public class TenantCodeHeaderFilter extends OncePerRequestFilter {


    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            String tenantCode = request.getHeader(TokenConstants.TENANT_CODE_HEADER_NAME);
            if (tenantCode != null && !tenantCode.isBlank()) {
                TenantContextHolder.setTenantCode(tenantCode);
            }
            filterChain.doFilter(request, response);
        } finally {
            // 必须清理！防止线程池复用串租户
            TenantContextHolder.clear();
        }
    }
}
