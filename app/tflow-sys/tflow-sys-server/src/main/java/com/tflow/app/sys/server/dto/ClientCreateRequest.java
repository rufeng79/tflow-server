package com.tflow.app.sys.server.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ClientCreateRequest {

    /**
     * 归属商户 id。
     *
     * <p>不传 = 当前商户（租户自建 client 走这条，和原来的行为一致）。
     * 传了别的商户只有平台租户能做 —— 平台运维在「客户端管理」里代租户建 client 用；
     * 普通商户传别人的 id 会直接报错，不会静默改成自己的。
     */
    @Min(value = 1, message = "{validation.tenantid.min}")
    private Long tenantId;

    @NotBlank(message = "{validation.clientid.notblank}")
    @Size(max = 32, message = "{validation.clientid.size}")
    private String clientId;

    @Size(max = 256, message = "{validation.clientsecret.size}")
    private String clientSecret;

    @Size(max = 256, message = "{validation.scope.size}")
    private String scope;

    @NotBlank(message = "{validation.authtype.notblank}")
    @Size(max = 256, message = "{validation.authtype.size}")
    private String authorizedGrantTypes;

    /**
     * 回调地址，多个用逗号分隔。
     *
     * <p>列是 TEXT（上限 65535 字节），这里按 20000 字符卡住，
     * 保证多字节字符也不会撑爆列。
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
     * 是否只能平台使用：1-是，0-否；缺省 0（租户自己的 client）。
     *
     * <p>只有平台租户（tenant_id = 1）能定这个值 —— 租户传了 1 会直接报错。
     */
    private Integer isPlatformOnly;
}
