package com.tflow.app.sys.server.response;

import lombok.Data;

import java.util.Date;

@Data
public class ClientResponse {

    private Long id;

    /**
     * 所属商户（租户）id
     *
     * <p>前端「菜单管理」「角色授权」的 client 下拉按它对齐当前商户 ——
     * 每个租户只能看到、配置自己名下的 client。
     */
    private Long tenantId;

    /**
     * 商户名称 —— 列表直接显示名称，前端不用拿 id 再查一次
     */
    private String tenantName;

    private String clientId;

    /*
     * 不返回 clientSecret：密钥只用于 OAuth2 的 client 认证，
     * 属于「只写不读」的凭据。列表 / 详情 / 下拉都不需要它，
     * 泄露出去等于把服务的身份交出去。重置密钥走 PUT /client/{id}。
     */

    private String scope;

    private String authorizedGrantTypes;

    private String redirectUri;

    private Integer accessTokenValidity;

    private Integer refreshTokenValidity;

    private String additionalInformation;

    private String description;

    private Integer status;

    /**
     * 是否只能平台使用：1-是，0-否
     */
    private Integer isPlatformOnly;

    private Long createBy;

    private String createUsername;

    private Long updateBy;

    private String updateUsername;

    private Date createTime;

    private Date updateTime;
}
