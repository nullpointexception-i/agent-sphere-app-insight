package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.mapper.MetricResultMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/** Stores immutable metric snapshots used by reports, traces and tools. */
@Service
public class MetricResultService {

    private static final String STATUS_COMPUTED = "COMPUTED";
    private static final int LIST_LIMIT = 500;

    private final MetricResultMapper resultMapper;

    public MetricResultService(MetricResultMapper resultMapper) {
        this.resultMapper = resultMapper;
    }

    @Transactional
    public MetricResult save(MetricResult result) {
        if (result == null || result.getTenantId() == null
                || !StringUtils.hasText(result.getPackCode())
                || !StringUtils.hasText(result.getMetricCode())) {
            throw new IllegalArgumentException("tenant, packCode and metricCode are required");
        }
        result.setStatus(STATUS_COMPUTED);
        result.setDeleteFlag(false);
        result.setCreatedAt(LocalDateTime.now());
        resultMapper.insert(result);
        return result;
    }

    public List<MetricResult> list(Long tenantId, String packCode, String metricCode,
                                   Long datasetVersionId, String period) {
        if (tenantId == null || !StringUtils.hasText(packCode)) {
            throw new IllegalArgumentException("tenant and packCode are required");
        }
        return resultMapper.selectList(Wrappers.<MetricResult>lambdaQuery()
                .eq(MetricResult::getTenantId, tenantId)
                .eq(MetricResult::getPackCode, packCode)
                .eq(StringUtils.hasText(metricCode), MetricResult::getMetricCode, metricCode)
                .eq(datasetVersionId != null, MetricResult::getDatasetVersionId,
                        datasetVersionId)
                .eq(StringUtils.hasText(period), MetricResult::getPeriod, period)
                .eq(MetricResult::getDeleteFlag, false)
                .orderByDesc(MetricResult::getId)
                .last("LIMIT " + LIST_LIMIT));
    }
}
