package com.tflow.app.auth.server.service.impl;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.auth.server.entity.SysOAuthClient;
import com.tflow.app.auth.server.mapper.SysOAuthClientMapper;
import com.tflow.app.auth.server.service.SysOAuthClientService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SysOAuthClientServiceImpl extends ServiceImpl<SysOAuthClientMapper, SysOAuthClient> implements SysOAuthClientService {

    @Override
    public SysOAuthClient getByClientId(Long tenantId, String clientId) {
        LambdaQueryWrapper<SysOAuthClient> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysOAuthClient::getClientId, clientId)
                .eq(SysOAuthClient::getTenantId, tenantId);
        return getBaseMapper().selectOne(wrapper);
    }
}
