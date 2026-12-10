package com.tflow.app.sys.api.feign.external;

import com.tflow.app.sys.api.feign.PermissionFeignClient;
import org.springframework.cloud.openfeign.FeignClient;

@FeignClient(
        name = "sys-server",
        url = "https://${oauth2.server.domain.api:api.myservice.xin}",
        path = "/external/sys-server/permission",
        primary = false
)
public interface ExternalPermissionFeignClient extends PermissionFeignClient {

}