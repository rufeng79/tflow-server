package com.tflow.gateway.filter;

import com.tflow.function.common.constant.ClientTypeConstants;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ClientTypeGlobalFilterTest {

    private final ClientTypeGlobalFilter filter = new ClientTypeGlobalFilter();

    @Test
    void mobileUserAgentSetsMobileHeader() {
        ServerWebExchange downstream = applyFilter(
                "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148 Safari/604.1",
                null);

        assertClientType(downstream, ClientTypeConstants.MOBILE);
    }

    @Test
    void desktopUserAgentSetsWebHeader() {
        ServerWebExchange downstream = applyFilter(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36",
                null);

        assertClientType(downstream, ClientTypeConstants.WEB);
    }

    @Test
    void missingUserAgentDefaultsToWeb() {
        ServerWebExchange downstream = applyFilter(null, null);

        assertClientType(downstream, ClientTypeConstants.WEB);
    }

    @Test
    void overridesClientSuppliedHeader() {
        ServerWebExchange downstream = applyFilter(
                "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36",
                ClientTypeConstants.WEB);

        assertClientType(downstream, ClientTypeConstants.MOBILE);
    }

    private ServerWebExchange applyFilter(String userAgent, String suppliedClientType) {
        var builder = MockServerHttpRequest.get("/api/test");
        if (userAgent != null) {
            builder.header(HttpHeaders.USER_AGENT, userAgent);
        }
        if (suppliedClientType != null) {
            builder.header(ClientTypeConstants.HEADER_NAME, suppliedClientType);
        }
        MockServerWebExchange exchange = MockServerWebExchange.from(builder.build());

        AtomicReference<ServerWebExchange> downstream = new AtomicReference<>();
        filter.filter(exchange, next -> {
            downstream.set(next);
            return Mono.empty();
        }).block();
        return downstream.get();
    }

    private static void assertClientType(ServerWebExchange exchange, String expected) {
        assertNotNull(exchange);
        assertEquals(expected, exchange.getRequest().getHeaders().getFirst(ClientTypeConstants.HEADER_NAME));
    }
}
