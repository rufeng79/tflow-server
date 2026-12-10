package com.tflow.app.auth.server.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.tflow.app.auth.server.entity.SysmTenant;

public interface SysmTenantService extends IService<SysmTenant> {

    /**
     * 根据租户编码查询租户
     * @param tenantCode 租户编码
     * @return 租户
     */
    SysmTenant getByCode(String tenantCode);
}
