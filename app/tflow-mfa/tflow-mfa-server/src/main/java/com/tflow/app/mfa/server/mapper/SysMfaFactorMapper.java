package com.tflow.app.mfa.server.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.tflow.app.mfa.server.entity.SysMfaFactor;
import org.apache.ibatis.annotations.Mapper;

/**
 * {@code mfa_factor} 表 MyBatis-Plus BaseMapper。
 *
 * <p>仅依赖 MyBatis-Plus 提供的通用方法；复杂查询写在 {@code service} 层用 {@code LambdaQueryWrapper} 表达。
 */
@Mapper
public interface SysMfaFactorMapper extends BaseMapper<SysMfaFactor> {
}