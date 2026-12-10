package com.tflow.gateway.filter;

import com.tflow.function.common.constant.TokenConstants;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Optional;

@Order(0) // 放在靠前执行，在认证、转发之前
public class LoginDomainTenantFilter implements GatewayFilter {

    private static final List<String> TARGET_PATHS = List.of(
            "/api/sys-server/oauth2/authorization/spring",
            "/api/internal-app-server/oauth2/authorization/spring"
    );
    private static final String EXCHANGE_ATTR_TENANT = "tenant_id";


    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getPath().value();

        // 只匹配 /api/login
        if (!TARGET_PATHS.contains(path)) {
            return chain.filter(exchange);
        }

        // 优先取 X-Forwarded-Host（nginx反向代理），兜底 Host
        String host = Optional.ofNullable(request.getHeaders().getFirst("X-Forwarded-Host"))
                .orElse(request.getHeaders().getFirst(HttpHeaders.HOST));

        String tenantId = parseTenantFromHost(host);
        if (tenantId != null && !tenantId.isBlank()) {
            // 1. 放入exchange属性，网关内部可用
            exchange.getAttributes().put(EXCHANGE_ATTR_TENANT, tenantId);
            // 2. 构造新request，追加请求头，转发给后端
            ServerHttpRequest newRequest = request.mutate()
                    .header(TokenConstants.TENANT_CODE_HEADER_NAME, tenantId)
                    .build();
            exchange = exchange.mutate().request(newRequest).build();
        }

        return chain.filter(exchange);
    }

    /**
     * 解析host，示例：admin.myservice.com → admin
     *
     * @param host host头，可能带端口 admin.myservice.com:8080
     */
    private String parseTenantFromHost(String host) {
        if (host == null || host.isBlank()) {
            return null;
        }
        // 去掉端口
        String domain = host.split(":")[0];
        String[] parts = domain.split("\\.");
        // 规则：admin.myservice.com 三段，取第一段
        // 限制：myservice.com（两段）直接返回null，避免主域名误识别
        if (parts.length >= 3) {
            String sub = parts[0];
            // 可以加白名单、正则校验，防止非法子域名
            if (!"www".equals(sub)) {
                return sub;
            }
        }
        return null;
    }
}
