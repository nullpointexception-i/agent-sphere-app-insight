package com.buukle.agent.insight.module.finding.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.buukle.agent.insight.module.finding.entity.Finding;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface FindingMapper extends BaseMapper<Finding> {
}
