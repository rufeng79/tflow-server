package com.tflow.app.sys.api.dto;


import java.util.Date;

public record OAuthClient(
        Long id,
        String clientId,
        String clientSecret,
        String scope,
        String authorizedGrantTypes,
        String redirectUri,
        Integer accessTokenValidity,
        Integer refreshTokenValidity,
        String additionalInformation,
        Integer status,
        Long createBy,
        Long updateBy,
        Date createTime,
        Date updateTime
) {
}
