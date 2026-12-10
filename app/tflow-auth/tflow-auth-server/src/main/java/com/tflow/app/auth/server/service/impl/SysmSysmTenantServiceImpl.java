package com.tflow.app.auth.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.auth.server.entity.SysmTenant;
import com.tflow.app.auth.server.mapper.SysmTenantMapper;
import com.tflow.app.auth.server.service.SysmTenantService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SysmSysmTenantServiceImpl extends ServiceImpl<SysmTenantMapper, SysmTenant> implements SysmTenantService {

    private final SysmTenantMapper sysmTenantMapper;

    @Override
    public SysmTenant getByCode(String tenantCode) {
        return this.getOne(
                new LambdaQueryWrapper<SysmTenant>()
                        .eq(SysmTenant::getTenantCode, tenantCode)
        );
    }
}
