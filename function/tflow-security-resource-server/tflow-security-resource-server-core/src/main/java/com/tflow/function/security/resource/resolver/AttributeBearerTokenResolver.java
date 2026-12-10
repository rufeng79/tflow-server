package com.tflow.function.security.resource.resolver;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;

public class AttributeBearerTokenResolver implements BearerTokenResolver {

    public static final String BEARER_TOKEN_ATTR_NAME = "bearerToken";

    @Override
    public String resolve(HttpServletRequest request) {
        return (String) request.getAttribute(BEARER_TOKEN_ATTR_NAME);
    }
}
