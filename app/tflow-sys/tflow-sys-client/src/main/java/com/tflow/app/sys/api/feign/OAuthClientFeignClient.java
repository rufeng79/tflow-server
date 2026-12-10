package com.tflow.app.sys.api.feign;

import com.tflow.app.sys.api.dto.OAuthClient;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(
        name = "sys-server",
        path = "/internal/client"
)
public interface OAuthClientFeignClient {

    @GetMapping("/{id}")
    OAuthClient getClientByClientId(@PathVariable("id") String id);
}