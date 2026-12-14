package com.tflow.app.auth.server.security.handler;

import com.tflow.function.common.constant.ClientTypeConstants;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientTypeAwareLoginUrlAuthenticationEntryPointTest {

    private final ClientTypeAwareLoginUrlAuthenticationEntryPoint entryPoint =
            new ClientTypeAwareLoginUrlAuthenticationEntryPoint();

    @Test
    void mobileClientRedirectsToLogin() throws Exception {
        MockHttpServletRequest request = requestWithClientType(ClientTypeConstants.MOBILE);
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint.commence(request, response, new InsufficientAuthenticationException("not logged in"));

        assertEquals("/login", response.getRedirectedUrl());
    }

    @Test
    void webClientKeepsOriginalLoginPage() throws Exception {
        MockHttpServletRequest request = requestWithClientType(ClientTypeConstants.WEB);
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint.commence(request, response, new InsufficientAuthenticationException("not logged in"));

        assertEquals("/auth-server/user/login", response.getRedirectedUrl());
    }

    @Test
    void missingHeaderKeepsOriginalLoginPage() throws Exception {
        MockHttpServletRequest request = requestWithClientType(null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint.commence(request, response, new InsufficientAuthenticationException("not logged in"));

        assertEquals("/auth-server/user/login", response.getRedirectedUrl());
    }

    private static MockHttpServletRequest requestWithClientType(String clientType) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth-server/oauth2/authorize");
        if (clientType != null) {
            request.addHeader(ClientTypeConstants.HEADER_NAME, clientType);
        }
        return request;
    }
}
