package com.tflow.web.filter;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TraceIdFilterTest {

    private static final String TRACE_ID = "463ac35c9f6413ad48485a3953bb6124";

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void writesCurrentTraceIdToResponseHeaderAndMdc() throws Exception {
        Tracer tracer = tracerWithSpan(TRACE_ID);
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> assertEquals(TRACE_ID, MDC.get(TraceIdFilter.TRACE_ID_MDC_KEY));

        new TraceIdFilter(tracer).doFilter(request, response, chain);

        assertEquals(TRACE_ID, response.getHeader(TraceIdFilter.TRACE_ID_HEADER));
        assertNull(MDC.get(TraceIdFilter.TRACE_ID_MDC_KEY));
    }

    @Test
    void currentTraceIdTakesPrecedenceOverRequestHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdFilter.TRACE_ID_HEADER, "from-upstream");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new TraceIdFilter(tracerWithSpan(TRACE_ID)).doFilter(request, response, new MockFilterChain());

        assertEquals(TRACE_ID, response.getHeader(TraceIdFilter.TRACE_ID_HEADER));
    }

    @Test
    void fallsBackToRequestHeaderWhenTracingIsDisabled() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdFilter.TRACE_ID_HEADER, "from-upstream");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new TraceIdFilter(Tracer.NOOP).doFilter(request, response, new MockFilterChain());

        assertEquals("from-upstream", response.getHeader(TraceIdFilter.TRACE_ID_HEADER));
    }

    @Test
    void generatesTraceIdWhenNothingIsAvailable() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        new TraceIdFilter(Tracer.NOOP).doFilter(request, response, new MockFilterChain());

        assertTrue(response.getHeader(TraceIdFilter.TRACE_ID_HEADER).matches("[0-9a-f]{32}"));
    }

    private static Tracer tracerWithSpan(String traceId) {
        TraceContext context = mock(TraceContext.class);
        when(context.traceId()).thenReturn(traceId);
        Span span = mock(Span.class);
        when(span.context()).thenReturn(context);
        Tracer tracer = mock(Tracer.class);
        when(tracer.currentSpan()).thenReturn(span);
        return tracer;
    }
}
