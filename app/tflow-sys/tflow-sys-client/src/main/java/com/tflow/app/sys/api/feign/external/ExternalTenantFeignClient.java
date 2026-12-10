package com.tflow.app.sys.api.feign.external;

import com.tflow.app.sys.api.feign.TenantFeignClient;
import org.springframework.cloud.openfeign.FeignClient;

@FeignClient(
        name = "sys-server",
        url = "https://${oauth2.server.domain.api:api.myservice.xin}",
        path = "/external/sys-server/tenant",
        primary = false
)
public interface ExternalTenantFeignClient extends TenantFeignClient {

}