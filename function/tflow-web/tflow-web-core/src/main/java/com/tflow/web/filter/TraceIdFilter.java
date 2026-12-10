package com.tflow.web.filter;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * 在接口响应头中返回 traceId，便于前端、网关和日志按同一个 id 串联排查问题。
 *
 * <p>优先使用当前链路上下文里的 traceId（与日志 MDC 里的 traceId 一致）；
 * 没有开启链路追踪时，依次回退到请求头、MDC，最后生成一个 32 位十六进制 id。
 * 生成的 id 会放进 MDC，让没有开启链路追踪时日志也能带上同一个 traceId。
 */
public class TraceIdFilter extends OncePerRequestFilter {

    public static final String TRACE_ID_HEADER = "traceId";
    public static final String TRACE_ID_MDC_KEY = "traceId";

    private static final String TRACE_ID_ATTRIBUTE = TraceIdFilter.class.getName() + ".traceId";

    private final Tracer tracer;

    public TraceIdFilter(Tracer tracer) {
        this.tracer = tracer;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String traceId = (String) request.getAttribute(TRACE_ID_ATTRIBUTE);
        if (traceId == null) {
            traceId = resolveTraceId(request);
            request.setAttribute(TRACE_ID_ATTRIBUTE, traceId);
        }
        response.setHeader(TRACE_ID_HEADER, traceId);

        boolean mdcSet = false;
        if (traceId != null && !traceId.equals(MDC.get(TRACE_ID_MDC_KEY))) {
            MDC.put(TRACE_ID_MDC_KEY, traceId);
            mdcSet = true;
        }
        try {
            filterChain.doFilter(request, response);
        } finally {
            if (mdcSet) {
                MDC.remove(TRACE_ID_MDC_KEY);
            }
        }
    }

    /**
     * 优先使用链路上下文里的 traceId，保证响应头与日志里的 traceId 一致。
     */
    private String resolveTraceId(HttpServletRequest request) {
        Span currentSpan = tracer.currentSpan();
        if (currentSpan != null && currentSpan.context() != null) {
            String fromSpan = currentSpan.context().traceId();
            if (hasText(fromSpan)) {
                return fromSpan;
            }
        }
        String fromMdc = MDC.get(TRACE_ID_MDC_KEY);
        if (hasText(fromMdc)) {
            return fromMdc;
        }
        String fromHeader = request.getHeader(TRACE_ID_HEADER);
        if (hasText(fromHeader)) {
            return fromHeader;
        }
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
