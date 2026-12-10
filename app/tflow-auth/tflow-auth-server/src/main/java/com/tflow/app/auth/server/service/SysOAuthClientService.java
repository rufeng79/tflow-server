package com.tflow.app.auth.server.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.tflow.app.auth.server.entity.SysOAuthClient;

public interface SysOAuthClientService extends IService<SysOAuthClient> {
    SysOAuthClient getByClientId(Long tenantId, String clientId);
}
