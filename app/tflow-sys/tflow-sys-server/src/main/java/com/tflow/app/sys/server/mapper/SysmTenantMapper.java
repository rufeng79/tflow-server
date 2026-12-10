package com.tflow.app.sys.server.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.tflow.app.sys.server.entity.SysmTenant;
import org.apache.ibatis.annotations.Mapper;
import org.springframework.context.annotation.Primary;

/**
 * 商户表 {@code tenant}。
 *
 * <p>租户是隔离的最外层，{@code tenant} 表本身没有 {@code tenant_id} 列，
 * 所以整个 mapper 都 {@code @InterceptorIgnore} 掉租户拦截器 ——
 * 否则平台超管查商户列表时会被加上 {@code tenant_id = 当前租户} 而查不全。
 */
@Mapper
@InterceptorIgnore(tenantLine = "true")
public interface SysmTenantMapper extends BaseMapper<SysmTenant> {

}
