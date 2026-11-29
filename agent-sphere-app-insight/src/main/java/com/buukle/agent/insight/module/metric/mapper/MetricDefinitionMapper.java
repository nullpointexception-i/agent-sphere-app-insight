package com.buukle.agent.insight.module.metric.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MetricDefinitionMapper extends BaseMapper<MetricDefinition> {
}
