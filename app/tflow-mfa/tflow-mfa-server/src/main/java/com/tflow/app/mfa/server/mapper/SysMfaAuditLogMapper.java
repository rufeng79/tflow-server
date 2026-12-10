package com.tflow.app.mfa.server.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.tflow.app.mfa.server.entity.SysMfaAuditLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * {@link SysMfaAuditLog} 的 MyBatis-Plus BaseMapper。
 *
 * <p>本表 insert-only，不提供 deleteById / updateById 等危险 API 的额外封装。
 */
@Mapper
public interface SysMfaAuditLogMapper extends BaseMapper<SysMfaAuditLog> {
}