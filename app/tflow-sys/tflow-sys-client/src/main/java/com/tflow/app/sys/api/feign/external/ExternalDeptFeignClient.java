package com.tflow.app.sys.api.feign.external;

import com.tflow.app.sys.api.feign.DeptFeignClient;
import org.springframework.cloud.openfeign.FeignClient;

@FeignClient(
        name = "sys-server",
        url = "https://${oauth2.server.domain.api:api.myservice.xin}",
        path = "/external/sys-server/dept",
        primary = false
)
public interface ExternalDeptFeignClient extends DeptFeignClient {

}