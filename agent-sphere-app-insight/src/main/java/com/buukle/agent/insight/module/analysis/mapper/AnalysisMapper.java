package com.buukle.agent.insight.module.analysis.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.buukle.agent.insight.module.analysis.entity.AnalysisRecord;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AnalysisMapper extends BaseMapper<AnalysisRecord> {
}
