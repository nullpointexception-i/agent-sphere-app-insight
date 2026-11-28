package com.buukle.agent.insight.module.dataset.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.buukle.agent.insight.module.dataset.entity.Dataset;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface DatasetMapper extends BaseMapper<Dataset> {
}
