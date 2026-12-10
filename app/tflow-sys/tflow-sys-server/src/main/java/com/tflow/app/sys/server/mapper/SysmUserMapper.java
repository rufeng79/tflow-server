package com.tflow.app.sys.server.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.tflow.app.sys.server.entity.SysmUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysmUserMapper extends BaseMapper<SysmUser> {

}
