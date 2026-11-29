package com.buukle.agent.insight.module.datasource.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.datasource.dto.DatasourceVO;
import com.buukle.agent.insight.module.datasource.entity.Datasource;
import com.buukle.agent.insight.module.datasource.mapper.DatasourceMapper;
import org.springframework.stereotype.Service;

import java.util.List;

/** Reads registered data sources for the current tenant. */
@Service
public class DatasourceService {

    private static final int LIST_LIMIT = 50;

    private final DatasourceMapper datasourceMapper;

    public DatasourceService(DatasourceMapper datasourceMapper) {
        this.datasourceMapper = datasourceMapper;
    }

    public List<DatasourceVO> list(Long tenantId) {
        return datasourceMapper.selectList(Wrappers.<Datasource>lambdaQuery()
                        .eq(Datasource::getTenantId, tenantId)
                        .eq(Datasource::getDeleteFlag, false)
                        .orderByDesc(Datasource::getId)
                        .last("LIMIT " + LIST_LIMIT))
                .stream()
                .map(item -> new DatasourceVO(item.getId(), item.getName(),
                        item.getSourceType(), item.getStatus(),
                        item.getCreatedByName(), item.getCreatedAt()))
                .toList();
    }

    public void requireOwned(Long datasourceId, Long tenantId) {
        Datasource datasource = datasourceMapper.selectOne(Wrappers.<Datasource>lambdaQuery()
                .eq(Datasource::getId, datasourceId)
                .eq(Datasource::getTenantId, tenantId)
                .eq(Datasource::getDeleteFlag, false));
        if (datasource == null) {
            throw new IllegalArgumentException("datasource not found");
        }
    }
}
