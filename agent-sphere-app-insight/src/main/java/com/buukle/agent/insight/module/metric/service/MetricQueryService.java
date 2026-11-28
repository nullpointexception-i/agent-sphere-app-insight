package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.entity.FieldMapping;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.FieldMappingMapper;
import com.buukle.agent.insight.module.metric.dto.MetricResultVO;
import com.buukle.agent.insight.module.metric.entity.Metric;
import com.buukle.agent.insight.module.metric.mapper.MetricMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Executes registered metrics over imported JSONB rows. */
@Service
public class MetricQueryService {

    private static final String AGG_SUM = "SUM";
    private static final String AGG_RATIO = "RATIO";
    private static final int RATIO_SCALE = 4;

    private final MetricMapper metricMapper;
    private final DatasetVersionMapper datasetVersionMapper;
    private final FieldMappingMapper fieldMappingMapper;
    private final DatasetRowMapper datasetRowMapper;

    public MetricQueryService(MetricMapper metricMapper, DatasetVersionMapper datasetVersionMapper,
                              FieldMappingMapper fieldMappingMapper, DatasetRowMapper datasetRowMapper) {
        this.metricMapper = metricMapper;
        this.datasetVersionMapper = datasetVersionMapper;
        this.fieldMappingMapper = fieldMappingMapper;
        this.datasetRowMapper = datasetRowMapper;
    }

    public MetricResultVO query(String code, Long datasetVersionId, Long tenantId) {
        if (!StringUtils.hasText(code)) {
            throw new IllegalArgumentException("metric code is required");
        }
        if (datasetVersionId == null) {
            throw new IllegalArgumentException("datasetVersionId is required");
        }
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        String normalized = code.trim().toUpperCase();
        Metric metric = metric(normalized, tenantId);
        DatasetVersion version = version(datasetVersionId, tenantId);

        BigDecimal value = AGG_RATIO.equalsIgnoreCase(metric.getAggregation())
                ? ratioValue(metric, datasetVersionId)
                : sumValue(metric.getSource(), datasetVersionId);
        return new MetricResultVO(normalized, metric.getUnit(), value,
                datasetVersionId, version.getVersion(),
                version.getAsOf() == null ? null : version.getAsOf().toString(),
                version.getRowCount() == null ? 0L : version.getRowCount());
    }

    private Metric metric(String code, Long tenantId) {
        Metric metric = metricMapper.selectOne(Wrappers.<Metric>lambdaQuery()
                .eq(Metric::getCode, code)
                .eq(Metric::getDeleteFlag, false)
                .in(Metric::getTenantId, 0L, tenantId)
                .orderByDesc(Metric::getTenantId)
                .last("LIMIT 1"));
        if (metric == null) {
            throw new IllegalArgumentException("unknown metric: " + code);
        }
        return metric;
    }

    private DatasetVersion version(Long datasetVersionId, Long tenantId) {
        DatasetVersion version = datasetVersionMapper.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getId, datasetVersionId)
                .eq(DatasetVersion::getTenantId, tenantId)
                .eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            throw new IllegalArgumentException("dataset version not found");
        }
        return version;
    }

    private BigDecimal sumValue(String semanticField, Long datasetVersionId) {
        if (!StringUtils.hasText(semanticField)) {
            throw new IllegalArgumentException("metric source is not configured");
        }
        String physical = physicalColumn(semanticField, datasetVersionId);
        BigDecimal value = datasetRowMapper.sumField(physical, datasetVersionId);
        return value == null ? BigDecimal.ZERO : value;
    }

    private BigDecimal ratioValue(Metric metric, Long datasetVersionId) {
        if (!StringUtils.hasText(metric.getNumeratorField())
                || !StringUtils.hasText(metric.getDenominatorField())) {
            throw new IllegalArgumentException("ratio metric is not configured: " + metric.getCode());
        }
        BigDecimal numerator = sumValue(metric.getNumeratorField(), datasetVersionId);
        BigDecimal denominator = sumValue(metric.getDenominatorField(), datasetVersionId);
        if (denominator.compareTo(BigDecimal.ZERO) == 0) {
            return null;
        }
        return numerator.divide(denominator, RATIO_SCALE, RoundingMode.HALF_UP);
    }

    private String physicalColumn(String semanticField, Long datasetVersionId) {
        FieldMapping mapping = fieldMappingMapper.selectOne(Wrappers.<FieldMapping>lambdaQuery()
                .eq(FieldMapping::getDatasetVersionId, datasetVersionId)
                .eq(FieldMapping::getSemanticField, semanticField)
                .eq(FieldMapping::getDeleteFlag, false)
                .last("LIMIT 1"));
        if (mapping == null) {
            throw new IllegalArgumentException("field mapping is missing: " + semanticField);
        }
        return mapping.getPhysicalColumn();
    }
}
