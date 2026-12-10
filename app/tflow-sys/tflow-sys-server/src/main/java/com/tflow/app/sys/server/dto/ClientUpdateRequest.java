package com.tflow.app.sys.server.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ClientUpdateRequest {

    @Size(max = 256, message = "{validation.clientsecret.size}")
    private String clientSecret;

    @Size(max = 256, message = "{validation.scope.size}")
    private String scope;

    @Size(max = 256, message = "{validation.authtype.size}")
    private String authorizedGrantTypes;

    /**
     * 回调地址，多个用逗号分隔（列是 TEXT，见 ClientCreateRequest 同名说明）。
     */
    @Size(max = 20000, message = "{validation.redirecturi.size}")
    private String redirectUri;

    private Integer accessTokenValidity;

    private Integer refreshTokenValidity;

    @Size(max = 4096, message = "{validation.additionalinfo.size}")
    private String additionalInformation;

    @Size(max = 255, message = "{validation.description.size}")
    private String description;

    @Min(value = 0, message = "{validation.status.min}")
    @Max(value = 1, message = "{validation.status.max}")
    private Integer status;

    /**
     * 是否只能平台使用：1-是，0-否；省略表示不修改。
     *
     * <p>只有平台租户（tenant_id = 1）能改这个字段。
     */
    private Integer isPlatformOnly;
}
