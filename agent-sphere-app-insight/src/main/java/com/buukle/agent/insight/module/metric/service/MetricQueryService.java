package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.entity.FieldMapping;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.FieldMappingMapper;
import com.buukle.agent.insight.module.metric.dto.MetricDefinitionVO;
import com.buukle.agent.insight.module.metric.dto.MetricBreakdownVO;
import com.buukle.agent.insight.module.metric.dto.MetricResultVO;
import com.buukle.agent.insight.module.metric.dto.MetricSeriesVO;
import com.buukle.agent.insight.module.metric.entity.Metric;
import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import com.buukle.agent.insight.module.metric.mapper.MetricMapper;
import com.buukle.agent.insight.pack.PackBindingService;
import com.buukle.agent.insight.pack.PackBindingStatus;
import com.buukle.agent.insight.pack.dto.PackBindingVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Set;

/** Executes registered metrics over imported JSONB rows. */
@Service
public class MetricQueryService {

    private static final String AGG_SUM = "SUM";
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String LEGACY_METRIC_MESSAGE =
            "legacy metric cannot be used for new calculations; select a current metric";
    private static final String AGG_RATIO = "RATIO";
    private static final int RATIO_SCALE = 4;
    private static final int BREAKDOWN_LIMIT = 50;
    private static final int QUERYABLE_VERSION_SCAN_LIMIT = 200;

    private final MetricMapper metricMapper;
    private final DatasetVersionMapper datasetVersionMapper;
    private final FieldMappingMapper fieldMappingMapper;
    private final DatasetRowMapper datasetRowMapper;
    private final MetricDefinitionService packDefinitions;
    private final PackBindingService packBindings;

    public MetricQueryService(MetricMapper metricMapper, DatasetVersionMapper datasetVersionMapper,
                              FieldMappingMapper fieldMappingMapper, DatasetRowMapper datasetRowMapper) {
        this(metricMapper, datasetVersionMapper, fieldMappingMapper, datasetRowMapper, null, null);
    }

    @Autowired
    public MetricQueryService(MetricMapper metricMapper, DatasetVersionMapper datasetVersionMapper,
                              FieldMappingMapper fieldMappingMapper, DatasetRowMapper datasetRowMapper,
                              MetricDefinitionService packDefinitions, PackBindingService packBindings) {
        this.metricMapper = metricMapper;
        this.datasetVersionMapper = datasetVersionMapper;
        this.fieldMappingMapper = fieldMappingMapper;
        this.datasetRowMapper = datasetRowMapper;
        this.packDefinitions = packDefinitions;
        this.packBindings = packBindings;
    }

    public DatasetVersion latestQueryable(Long tenantId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        Set<String> fields = new java.util.HashSet<>();
        for (Metric metric : metricMapper.selectList(Wrappers.<Metric>lambdaQuery()
                .in(Metric::getTenantId, 0L, tenantId)
                .eq(Metric::getStatus, "ACTIVE")
                .eq(Metric::getDeleteFlag, false))) {
            addField(fields, metric.getSource());
            addField(fields, metric.getNumeratorField());
            addField(fields, metric.getDenominatorField());
        }
        List<DatasetVersion> versions = datasetVersionMapper.selectList(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getDeleteFlag, false)
                        .orderByDesc(DatasetVersion::getId)
                        .last("LIMIT " + QUERYABLE_VERSION_SCAN_LIMIT));
        if (versions.isEmpty()) {
            return null;
        }
        if (fields.isEmpty()) {
            return versions.get(0);
        }
        // The newest version is not necessarily the reportable fact table: tenants also import
        // dimension/reference worksheets. Prefer the newest version that maps at least one metric field.
        for (DatasetVersion version : versions) {
            Long mapped = fieldMappingMapper.selectCount(Wrappers.<FieldMapping>lambdaQuery()
                    .eq(FieldMapping::getDatasetVersionId, version.getId())
                    .in(FieldMapping::getSemanticField, fields)
                    .eq(FieldMapping::getDeleteFlag, false));
            if (mapped != null && mapped > 0) {
                return version;
            }
        }
        return versions.get(0);
    }

    private static void addField(Set<String> fields, String field) {
        if (StringUtils.hasText(field)) {
            fields.add(field.trim());
        }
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

    public List<MetricDefinitionVO> definitions(Long tenantId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        if (packDefinitions != null && packBindings != null) {
            List<PackBindingVO> active = packBindings.list(tenantId).stream()
                    .filter(binding -> PackBindingStatus.ACTIVE.name().equals(binding.status()))
                    .toList();
            if (active.size() == 1) {
                return packDefinitions.definitions(tenantId, active.getFirst().packCode()).stream()
                        .map(MetricQueryService::packDefinition)
                        .toList();
            }
        }
        return metricMapper.selectList(Wrappers.<Metric>lambdaQuery()
                        .in(Metric::getTenantId, 0L, tenantId)
                        .eq(Metric::getStatus, STATUS_ACTIVE)
                        .eq(Metric::getDeleteFlag, false)
                        .orderByAsc(Metric::getCode))
                .stream()
                .map(metric -> new MetricDefinitionVO(metric.getCode(),
                        metric.getName(), metric.getUnit(), metric.getAggregation(),
                        metric.getSource(), metric.getVersion(), metric.getDefinition(),
                        metric.getLimitations()))
                .toList();
    }

    private static MetricDefinitionVO packDefinition(MetricDefinition definition) {
        return new MetricDefinitionVO(definition.getMetricCode(), definition.getName(),
                definition.getUnit(), definition.getAggregation(), definition.getFormula(),
                definition.getVersion(), definition.getDefinition(), definition.getLimitations());
    }

    public MetricSeriesVO series(String code, Long datasetVersionId, Long tenantId) {        if (!StringUtils.hasText(code) || datasetVersionId == null || tenantId == null) {
            throw new IllegalArgumentException("code, datasetVersionId and tenant are required");
        }
        DatasetVersion version = version(datasetVersionId, tenantId);
        List<DatasetVersion> versions = datasetVersionMapper.selectList(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getDatasetId, version.getDatasetId())
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getDeleteFlag, false)
                        .orderByAsc(DatasetVersion::getAsOf)
                        .orderByAsc(DatasetVersion::getId)
                        .last("LIMIT 24"));
        List<MetricSeriesVO.Point> points = new java.util.ArrayList<>();
        String unit = null;
        for (DatasetVersion item : versions) {
            try {
                MetricResultVO result = query(code, item.getId(), tenantId);
                if (unit == null) {
                    unit = result.unit();
                }
                points.add(new MetricSeriesVO.Point(item.getVersion(),
                        item.getAsOf() == null ? null : item.getAsOf().toString(),
                        result.value()));
            } catch (IllegalArgumentException ignored) {
                // A version without the mapped field is omitted from the series.
            }
        }
        return new MetricSeriesVO(code.trim().toUpperCase(), unit, points);
    }

    /** Breaks a metric down by one semantic dimension such as order_line. */
    public MetricBreakdownVO breakdown(String code, Long datasetVersionId,
                                       String dimension, Long tenantId) {
        if (!StringUtils.hasText(code) || datasetVersionId == null || tenantId == null) {
            throw new IllegalArgumentException("code, datasetVersionId and tenant are required");
        }
        String normalized = code.trim().toUpperCase();
        String group = StringUtils.hasText(dimension) ? dimension.trim() : "order_line";
        Metric metric = metric(normalized, tenantId);
        version(datasetVersionId, tenantId);
        String groupField = physicalColumn(group, datasetVersionId);
        List<MetricBreakdownVO.Row> rows;
        if (AGG_RATIO.equalsIgnoreCase(metric.getAggregation())) {
            if (!StringUtils.hasText(metric.getNumeratorField())
                    || !StringUtils.hasText(metric.getDenominatorField())) {
                throw new IllegalArgumentException("ratio metric is not configured: " + normalized);
            }
            rows = datasetRowMapper.groupedRatio(
                    physicalColumn(metric.getNumeratorField(), datasetVersionId),
                    physicalColumn(metric.getDenominatorField(), datasetVersionId),
                    groupField, datasetVersionId, BREAKDOWN_LIMIT);
        } else {
            rows = datasetRowMapper.groupedSum(
                    physicalColumn(metric.getSource(), datasetVersionId),
                    groupField, datasetVersionId, BREAKDOWN_LIMIT);
        }
        List<MetricBreakdownVO.Item> items = rows.stream()
                .map(row -> new MetricBreakdownVO.Item(row.objectKey(),
                        value(metric, row)))
                .toList();
        return new MetricBreakdownVO(normalized, metric.getUnit(), group, items);
    }

    private static BigDecimal value(Metric metric, MetricBreakdownVO.Row row) {
        if (!AGG_RATIO.equalsIgnoreCase(metric.getAggregation())) {
            return row.numerator();
        }
        if (row.denominator() == null || row.denominator().compareTo(BigDecimal.ZERO) == 0) {
            return null;
        }
        return row.numerator().divide(row.denominator(), RATIO_SCALE, RoundingMode.HALF_UP);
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
        if (!STATUS_ACTIVE.equalsIgnoreCase(metric.getStatus())) {
            throw new IllegalArgumentException(LEGACY_METRIC_MESSAGE);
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
