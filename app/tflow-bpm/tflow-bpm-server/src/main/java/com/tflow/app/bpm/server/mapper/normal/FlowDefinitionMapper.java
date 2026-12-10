package com.tflow.app.bpm.server.mapper.normal;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.tflow.app.bpm.server.entity.FlowDefinition;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface FlowDefinitionMapper extends BaseMapper<FlowDefinition> {
}