package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.dto.DatasetPeriodVO;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.metric.dto.PackMetricResultVO;
import com.buukle.agent.insight.module.metric.dto.PackMetricSeriesVO;
import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.mapper.MetricResultMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Stores immutable metric snapshots used by reports, traces and tools. */
@Service
public class MetricResultService {

    private static final int LIST_LIMIT = 500;
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String KIND_LEGACY = "LEGACY";
    private static final String LEGACY_METRIC_MESSAGE =
            "legacy metric cannot be used for new calculations; select a current metric";

    public static final String SCOPE_ALL = "ALL";

    private final MetricResultMapper resultMapper;
    private final MetricDefinitionService definitions;
    private final DatasetService datasets;

    public MetricResultService(MetricResultMapper resultMapper, MetricDefinitionService definitions,
                               DatasetService datasets) {
        this.resultMapper = resultMapper;
        this.definitions = definitions;
        this.datasets = datasets;
    }

    /** Resolve only snapshots compatible with this published input and the current definition. */
    public List<PackMetricResultVO> performance(Long tenantId, String packCode, Long versionId,
                                               String period, String scope, List<Long> resultIds) {
        return performance(tenantId, packCode, versionId, period, scope, resultIds, null);
    }

    /** Same resolution narrowed to one metric code inside the query when provided. */
    public List<PackMetricResultVO> performance(Long tenantId, String packCode, Long versionId,
                                               String period, String scope, List<Long> resultIds,
                                               String metricCode) {
        DatasetVersionVO version = datasets.version(versionId, tenantId);
        DatasetService.requirePublishedMonth(version, period);
        datasets.requireReleaseIdentity(tenantId, version);
        boolean pinned = resultIds != null;
        if (pinned && resultIds.isEmpty()) {
            return List.of();
        }
        Map<String, MetricDefinition> current = new HashMap<>();
        definitions.definitions(tenantId, packCode).stream()
                .sorted(Comparator.comparing(MetricDefinition::getId))
                .forEach(item -> current.put(item.getMetricCode(), item));
        List<MetricResult> results = resultMapper.selectList(Wrappers.<MetricResult>lambdaQuery()
                .eq(MetricResult::getTenantId, tenantId)
                .eq(MetricResult::getPackCode, packCode)
                .eq(MetricResult::getDatasetVersionId, version.id())
                .eq(MetricResult::getPeriod, version.businessMonth())
                .eq(MetricResult::getAsOf, version.asOf())
                .eq(MetricResult::getScopeType, scope)
                .eq(StringUtils.hasText(metricCode), MetricResult::getMetricCode, metricCode)
                .isNull(MetricResult::getScopeKey)
                .isNull(MetricResult::getDimensions)
                .eq(MetricResult::getDeleteFlag, false)
                .in(pinned, MetricResult::getId, resultIds)
                .orderByDesc(MetricResult::getId));
        Map<String, PackMetricResultVO> selected = new LinkedHashMap<>();
        for (MetricResult result : results) {
            MetricDefinition definition = current.get(result.getMetricCode());
            if (definition != null && Objects.equals(definition.getVersion(), result.getMetricVersion())
                    && Objects.equals(definition.getFormula(), result.getFormulaSnapshot())
                    && Objects.equals(definition.getUnit(), result.getUnit())) {
                selected.putIfAbsent(result.getMetricCode(), PackMetricResultVO.from(result));
            }
        }
        if (pinned && selected.size() != resultIds.size()) {
            throw new IllegalArgumentException("metric result conflicts with period, version, scope or definition");
        }
        return List.copyOf(selected.values());
    }

    /** Reading a trend never executes a formula or chooses between competing published versions. */
    public PackMetricSeriesVO series(Long tenantId, String packCode, String metricCode,
                                     List<String> periods, Long resultId) {
        MetricDefinition definition = definitions.require(tenantId, packCode, metricCode, null);
        if (KIND_LEGACY.equalsIgnoreCase(definition.getKind())
                || (definition.getStatus() != null
                && !STATUS_ACTIVE.equalsIgnoreCase(definition.getStatus()))) {
            throw new IllegalArgumentException(LEGACY_METRIC_MESSAGE);
        }
        PackMetricResultVO pinned = resultId == null ? null : detail(resultId, tenantId);
        if (pinned != null && (!packCode.equals(pinned.packCode()) || !metricCode.equals(pinned.metricCode())
                || !SCOPE_ALL.equals(pinned.scopeType()) || pinned.scopeKey() != null
                || !periods.contains(pinned.period()) || !definition.getVersion().equals(pinned.metricVersion())
                || !Objects.equals(definition.getFormula(), pinned.formulaSnapshot())
                || !Objects.equals(definition.getUnit(), pinned.unit()))) {
            throw new IllegalArgumentException("incompatible series result");
        }
        Map<String, PackMetricSeriesVO.Point> points = new HashMap<>();
        Map<String, DatasetPeriodVO.PublishedVersion> permitted = permittedVersions(tenantId, periods);
        if (pinned != null) {
            DatasetVersionVO version = datasets.version(pinned.datasetVersionId(), tenantId);
            DatasetService.requirePublishedMonth(version, pinned.period());
            datasets.requireReleaseIdentity(tenantId, version);
            if (!version.asOf().equals(pinned.asOf())) {
                throw new IllegalArgumentException("period conflicts with metric result");
            }
            points.put(pinned.period(), new PackMetricSeriesVO.Point(pinned.period(), pinned.value(),
                    pinned.datasetVersionId(), pinned.id()));
        }
        for (MetricResult result : resultMapper.selectList(Wrappers.<MetricResult>lambdaQuery()
                .eq(MetricResult::getTenantId, tenantId)
                .eq(MetricResult::getPackCode, packCode)
                .eq(MetricResult::getMetricCode, metricCode)
                .eq(MetricResult::getMetricVersion, definition.getVersion())
                .eq(MetricResult::getScopeType, SCOPE_ALL)
                .isNull(MetricResult::getScopeKey)
                .isNull(MetricResult::getDimensions)
                .in(MetricResult::getPeriod, periods)
                .eq(MetricResult::getDeleteFlag, false)
                .orderByDesc(MetricResult::getId))) {
            var version = permitted.get(result.getPeriod());
            if (version != null && version.id().equals(result.getDatasetVersionId())
                    && version.asOf().equals(result.getAsOf())
                    && Objects.equals(result.getUnit(), definition.getUnit())
                    && Objects.equals(result.getFormulaSnapshot(), definition.getFormula())) {
                points.putIfAbsent(result.getPeriod(), new PackMetricSeriesVO.Point(result.getPeriod(),
                        result.getValue(), result.getDatasetVersionId(), result.getId()));
            }
        }
        return new PackMetricSeriesVO(metricCode, definition.getName(), definition.getUnit(),
                periods.stream().map(period -> points.getOrDefault(period,
                        new PackMetricSeriesVO.Point(period, null, null, null))).toList());
    }

    private Map<String, DatasetPeriodVO.PublishedVersion> permittedVersions(Long tenantId,
                                                                             List<String> periods) {
        Map<String, DatasetPeriodVO.PublishedVersion> permitted = new HashMap<>();
        List<String> unresolved = new ArrayList<>();
        for (String period : periods) {
            DatasetVersionVO release = datasets.currentRelease(tenantId, period);
            if (release == null) {
                unresolved.add(period);
            } else {
                DatasetService.requirePublishedMonth(release, period);
                permitted.put(period, new DatasetPeriodVO.PublishedVersion(release.id(),
                        release.version(), release.asOf(), release.rowCount()));
            }
        }
        if (unresolved.isEmpty()) {
            return permitted;
        }
        for (var month : datasets.periods(tenantId).items()) {
            if (!unresolved.contains(month.period()) || month.versions().size() != 1
                    || month.asOf() == null) {
                continue;
            }
            permitted.put(month.period(), month.versions().getFirst());
        }
        return permitted;
    }

    /** Validate pinned results before an outline is accepted for a monthly report. */
    public void requireCompatible(Long tenantId, String period, Long versionId,
                                  String scope, List<Long> resultIds) {
        if (resultIds == null || resultIds.isEmpty()) {
            return;
        }
        DatasetVersionVO version = datasets.version(versionId, tenantId);
        DatasetService.requirePublishedMonth(version, period);
        for (Long resultId : resultIds) {
            PackMetricResultVO result = detail(resultId, tenantId);
            if (!Objects.equals(result.datasetVersionId(), version.id())
                    || !Objects.equals(result.period(), period)
                    || !Objects.equals(result.asOf(), version.asOf())
                    || !Objects.equals(result.scopeType(), scope)
                    || result.scopeKey() != null) {
                throw new IllegalArgumentException("metric result conflicts with period, version or scope");
            }
        }
    }

    public PackMetricResultVO detail(Long id, Long tenantId) {
        if (id == null || tenantId == null) {
            throw new IllegalArgumentException("result id and tenant are required");
        }
        MetricResult result = resultMapper.selectOne(Wrappers.<MetricResult>lambdaQuery()
                .eq(MetricResult::getTenantId, tenantId)
                .eq(MetricResult::getId, id)
                .eq(MetricResult::getDeleteFlag, false));
        if (result == null) {
            throw new IllegalArgumentException("metric result not found");
        }
        return PackMetricResultVO.from(result);
    }

    @Transactional
    public MetricResult save(MetricResult result) {
        if (result == null || result.getTenantId() == null
                || !StringUtils.hasText(result.getPackCode())
                || !StringUtils.hasText(result.getMetricCode())) {
            throw new IllegalArgumentException("tenant, packCode and metricCode are required");
        }
        if (result.getValue() != null) {
            result.setStatus(MetricResultStatus.COMPUTED.name());
        } else if (!StringUtils.hasText(result.getStatus())) {
            result.setStatus(MetricResultStatus.MISSING_INPUT.name());
        }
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
