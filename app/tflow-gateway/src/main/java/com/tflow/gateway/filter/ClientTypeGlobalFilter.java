package com.tflow.gateway.filter;

import com.tflow.function.common.constant.ClientTypeConstants;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.regex.Pattern;

/**
 * 解析 User-Agent，统一向后端应用传递客户端类型请求头。
 */
@Component
public class ClientTypeGlobalFilter implements GlobalFilter, Ordered {

    private static final Pattern MOBILE_USER_AGENT = Pattern.compile(
            "Android|iPhone|iPad|iPod|Windows Phone|IEMobile|Mobile|BlackBerry|Opera Mini",
            Pattern.CASE_INSENSITIVE);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String userAgent = exchange.getRequest().getHeaders().getFirst(HttpHeaders.USER_AGENT);
        String clientType = isMobile(userAgent) ? ClientTypeConstants.MOBILE : ClientTypeConstants.WEB;

        // 覆盖客户端可能伪造的同名请求头，保证后端拿到的始终是网关判定结果
        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> headers.set(ClientTypeConstants.HEADER_NAME, clientType))
                .build();

        return chain.filter(exchange.mutate().request(request).build());
    }

    static boolean isMobile(String userAgent) {
        return userAgent != null && MOBILE_USER_AGENT.matcher(userAgent).find();
    }

    @Override
    public int getOrder() {
        // 尽早执行，后续过滤器和后端应用都能读到该请求头
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}
