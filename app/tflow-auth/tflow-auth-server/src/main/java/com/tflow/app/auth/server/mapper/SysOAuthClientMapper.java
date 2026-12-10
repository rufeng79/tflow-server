package com.tflow.app.auth.server.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.tflow.app.auth.server.entity.SysOAuthClient;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface SysOAuthClientMapper extends BaseMapper<SysOAuthClient> {
}
