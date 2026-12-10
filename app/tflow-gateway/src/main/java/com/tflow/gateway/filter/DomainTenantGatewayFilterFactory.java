package com.tflow.gateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.stereotype.Component;


@Component
public class DomainTenantGatewayFilterFactory extends AbstractGatewayFilterFactory<DomainTenantGatewayFilterFactory.Config> {

    public DomainTenantGatewayFilterFactory() {
        super(Config.class);
    }

    @Override
    public GatewayFilter apply(Config config) {
        return new LoginDomainTenantFilter();
    }

    public static class Config {
    }
}
