package com.tflow.function.security.resource.interceptor;

import com.tflow.function.common.constant.TokenConstants;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;


@RequiredArgsConstructor
public class TenantCodeInterceptor implements ClientHttpRequestInterceptor {

    private final String tenantCode;

    @Override
    public ClientHttpResponse intercept(
            HttpRequest request, byte[] body, ClientHttpRequestExecution execution) throws IOException {

        HttpHeaders headers = request.getHeaders();
        if (!headers.containsHeader(TokenConstants.FEIGN_TENANT_CODE_HEADER_NAME)) {
            headers.add(TokenConstants.FEIGN_TENANT_CODE_HEADER_NAME, tenantCode);
        }
        return execution.execute(request, body);
    }

}
