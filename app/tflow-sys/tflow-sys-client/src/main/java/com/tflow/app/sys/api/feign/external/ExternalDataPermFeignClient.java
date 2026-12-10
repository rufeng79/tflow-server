package com.tflow.app.sys.api.feign.external;

import com.tflow.app.sys.api.feign.DataPermFeignClient;
import org.springframework.cloud.openfeign.FeignClient;

@FeignClient(
        name = "sys-server",
        url = "https://${oauth2.server.domain.api:api.myservice.xin}",
        path = "/external/sys-server/data-perm",
        primary = false
)
public interface ExternalDataPermFeignClient extends DataPermFeignClient {

}