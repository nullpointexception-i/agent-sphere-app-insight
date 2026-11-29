package com.buukle.agent.insight.module.metric.service;

import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.FieldMappingVO;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.dataset.service.FieldMappingService;
import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.dto.PackMetricSeriesVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Executes a pack metric against one dataset version and stores the result snapshot. */
@Service
public class MetricExecutionService {

    private static final String SCOPE_ALL = "ALL";

    private final MetricDefinitionService definitionService;
    private final MetricResultService resultService;
    private final FieldMappingService fieldMappingService;
    private final DatasetRowMapper datasetRowMapper;
    private final DatasetService datasetService;
    private final MetricFormulaEngine formulaEngine = new MetricFormulaEngine();

    public MetricExecutionService(MetricDefinitionService definitionService,
                                  MetricResultService resultService,
                                  FieldMappingService fieldMappingService,
                                  DatasetRowMapper datasetRowMapper,
                                  DatasetService datasetService) {
        this.definitionService = definitionService;
        this.resultService = resultService;
        this.fieldMappingService = fieldMappingService;
        this.datasetRowMapper = datasetRowMapper;
        this.datasetService = datasetService;
    }

    @Transactional
    public MetricResult execute(Long tenantId, String packCode, String metricCode,
                                Long datasetVersionId, String period) {
        if (tenantId == null || !StringUtils.hasText(packCode)
                || !StringUtils.hasText(metricCode) || datasetVersionId == null) {
            throw new IllegalArgumentException(
                    "tenant, packCode, metricCode and datasetVersionId are required");
        }
        MetricDefinition definition = definitionService.require(
                tenantId, packCode, metricCode, null);
        DatasetVersionVO version = datasetService.version(datasetVersionId, tenantId);
        MetricResult result = evaluate(tenantId, packCode, definition, version, period);
        return resultService.save(result);
    }

    /**
     * Executes a metric against the first visible dataset version that can produce a value.
     *
     * <p>Phase 1 imports one dataset version per Excel sheet. This method lets a metric find the
     * sheet that maps its semantic fields without hard-coding sheet names in the metric engine.
     */
    @Transactional
    public MetricResult executeAuto(Long tenantId, String packCode, String metricCode,
                                    String period) {
        if (tenantId == null || !StringUtils.hasText(packCode)
                || !StringUtils.hasText(metricCode)) {
            throw new IllegalArgumentException("tenant, packCode and metricCode are required");
        }
        MetricDefinition definition = definitionService.require(
                tenantId, packCode, metricCode, null);
        for (DatasetVersionVO version : datasetService.versions(tenantId, null)) {
            MetricResult result = evaluate(tenantId, packCode, definition, version, period);
            if (result.getValue() != null) {
                return resultService.save(result);
            }
        }
        throw new IllegalArgumentException("no dataset version can compute metric: " + metricCode);
    }

    /** Computes one metric for each requested period; missing periods return a null value. */
    @Transactional
    public PackMetricSeriesVO series(Long tenantId, String packCode, String metricCode,
                                     List<String> periods) {
        MetricDefinition definition = definitionService.require(
                tenantId, packCode, metricCode, null);
        List<PackMetricSeriesVO.Point> points = new ArrayList<>();
        for (String period : periods) {
            try {
                MetricResult result = executeAuto(tenantId, packCode, metricCode, period);
                points.add(new PackMetricSeriesVO.Point(
                        period, result.getValue(), result.getDatasetVersionId()));
            } catch (IllegalArgumentException e) {
                points.add(new PackMetricSeriesVO.Point(period, null, null));
            }
        }
        return new PackMetricSeriesVO(definition.getMetricCode(), definition.getName(),
                definition.getUnit(), points);
    }

    private MetricResult evaluate(Long tenantId, String packCode, MetricDefinition definition,
                                  DatasetVersionVO version, String period) {
        Provider provider = new Provider(tenantId, packCode, version.id(),
                version, definition.getMetricCode());
        BigDecimal value = formulaEngine.evaluate(definition.getFormula(), provider);

        MetricResult result = new MetricResult();
        result.setTenantId(tenantId);
        result.setPackCode(packCode);
        result.setMetricCode(definition.getMetricCode());
        result.setMetricVersion(definition.getVersion());
        result.setDatasetVersionId(version.id());
        result.setPeriod(StringUtils.hasText(period) ? period.trim() : null);
        result.setAsOf(version.asOf());
        result.setScopeType(SCOPE_ALL);
        result.setUnit(definition.getUnit());
        result.setFormulaSnapshot(definition.getFormula());
        result.setValue(value);
        return result;
    }

    private final class Provider implements MetricFormulaEngine.MetricValueProvider {

        private final Long tenantId;
        private final String packCode;
        private final Long datasetVersionId;
        private final Map<String, String> physicalColumns;
        private final Set<String> visiting;

        private Provider(Long tenantId, String packCode, Long datasetVersionId,
                         DatasetVersionVO version, String rootMetricCode) {
            this.tenantId = tenantId;
            this.packCode = packCode;
            this.datasetVersionId = datasetVersionId;
            this.physicalColumns = columns(version.id());
            this.visiting = new LinkedHashSet<>();
            this.visiting.add(rootMetricCode);
        }

        @Override
        public BigDecimal sum(String field) {
            String physical = physicalColumns.get(field);
            return physical == null ? null : datasetRowMapper.sumField(physical, datasetVersionId);
        }

        @Override
        public BigDecimal sumWhere(String field, String flagField, BigDecimal threshold) {
            String physical = physicalColumns.get(field);
            String flag = physicalColumns.get(flagField);
            if (physical == null || flag == null || threshold == null) {
                return null;
            }
            return datasetRowMapper.sumWherePositive(physical, flag, threshold, datasetVersionId);
        }

        @Override
        public BigDecimal metric(String code) {
            if (!visiting.add(code)) {
                throw new IllegalArgumentException("cyclic metric reference: " + code);
            }
            try {
                MetricDefinition nested = definitionService.require(tenantId, packCode, code, null);
                if (!StringUtils.hasText(nested.getFormula())) {
                    throw new IllegalArgumentException("metric formula is missing: " + code);
                }
                return formulaEngine.evaluate(nested.getFormula(), this);
            } finally {
                visiting.remove(code);
            }
        }

        private Map<String, String> columns(Long versionId) {
            Map<String, String> columns = new HashMap<>();
            for (FieldMappingVO mapping : fieldMappingService.list(versionId, tenantId)) {
                columns.putIfAbsent(mapping.semanticField(), mapping.physicalColumn());
            }
            return columns;
        }
    }
}
