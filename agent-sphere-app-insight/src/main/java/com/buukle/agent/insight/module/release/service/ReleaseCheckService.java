package com.buukle.agent.insight.module.release.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.dto.FieldMappingVO;
import com.buukle.agent.insight.module.dataset.dto.QualityCheckVO;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.dataset.service.FieldMappingService;
import com.buukle.agent.insight.module.dataset.service.QualityCheckService;
import com.buukle.agent.insight.module.metric.dto.MetricResultVO;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.service.MetricQueryService;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import com.buukle.agent.insight.pack.PackBindingService;
import com.buukle.agent.insight.pack.dto.PackBindingVO;
import com.buukle.agent.insight.module.release.dto.ReleaseCheckVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Validates a candidate dataset version before it becomes the analysis baseline. */
@Service
public class ReleaseCheckService {

    private static final String STATUS_PUBLISHED = DatasetService.STATUS_PUBLISHED;
    private static final String CHECK_PERIOD = "PERIOD";
    private static final String CHECK_ROWS = "ROWS";
    private static final String CHECK_MAPPING = "MAPPING";
    private static final String CHECK_QUALITY = "QUALITY";
    private static final String CHECK_RECONCILIATION = "RECONCILIATION";
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final List<String> IMPACT_METRICS = List.of(
            "SALES_REVENUE", "DIRECT_COST", "OPERATING_PROFIT");
    private static final long MIN_ROWS = 1L;

    private final DatasetVersionMapper datasetVersionMapper;
    private final FieldMappingService fieldMappingService;
    private final QualityCheckService qualityCheckService;
    private final MetricQueryService metricQueryService;
    private final MetricResultService metricResultService;
    private final PackBindingService packBindingService;

    public ReleaseCheckService(DatasetVersionMapper datasetVersionMapper,
                               FieldMappingService fieldMappingService,
                               QualityCheckService qualityCheckService,
                               MetricQueryService metricQueryService) {
        this(datasetVersionMapper, fieldMappingService, qualityCheckService,
                metricQueryService, null, null);
    }

    @Autowired
    public ReleaseCheckService(DatasetVersionMapper datasetVersionMapper,
                               FieldMappingService fieldMappingService,
                               QualityCheckService qualityCheckService,
                               MetricQueryService metricQueryService,
                               MetricResultService metricResultService,
                               PackBindingService packBindingService) {
        this.datasetVersionMapper = datasetVersionMapper;
        this.fieldMappingService = fieldMappingService;
        this.qualityCheckService = qualityCheckService;
        this.metricQueryService = metricQueryService;
        this.metricResultService = metricResultService;
        this.packBindingService = packBindingService;
    }

    public ReleaseCheckVO check(Long versionId, Long tenantId) {
        DatasetVersion candidate = require(versionId, tenantId);
        List<ReleaseCheckVO.Check> checks = new ArrayList<>();
        checks.add(new ReleaseCheckVO.Check(CHECK_PERIOD, candidate.getAsOf() != null,
                candidate.getAsOf() != null ? "asOf=" + candidate.getAsOf() : "asOf missing"));
        long rows = candidate.getRowCount() == null ? 0L : candidate.getRowCount();
        checks.add(new ReleaseCheckVO.Check(CHECK_ROWS, rows >= MIN_ROWS,
                "rows=" + rows));

        List<FieldMappingVO> mappings = fieldMappingService.list(versionId, tenantId);
        Set<String> fields = new HashSet<>();
        for (FieldMappingVO mapping : mappings) {
            fields.add(mapping.semanticField());
        }
        boolean mapped = !mappings.isEmpty();
        checks.add(new ReleaseCheckVO.Check(CHECK_MAPPING, mapped,
                "fields=" + fields.size()));

        List<QualityCheckVO> quality = qualityCheckService.latest(versionId, tenantId);
        boolean qualityPassed = !quality.isEmpty()
                && quality.stream().noneMatch(item -> "WARN".equalsIgnoreCase(item.status()));
        checks.add(new ReleaseCheckVO.Check(CHECK_QUALITY, qualityPassed,
                quality.isEmpty() ? "no quality checks" : "checks=" + quality.size()));

        DatasetVersion baseline = baseline(candidate, tenantId);
        List<ReleaseCheckVO.Impact> impacts = impacts(baseline, candidate, tenantId);
        boolean reconciliation = true;
        for (ReleaseCheckVO.Impact impact : impacts) {
            if (impact.after() == null) {
                reconciliation = false;
                break;
            }
        }
        checks.add(new ReleaseCheckVO.Check(CHECK_RECONCILIATION, reconciliation,
                reconciliation ? "metrics computable" : "metrics missing after release"));

        boolean passed = checks.stream().allMatch(ReleaseCheckVO.Check::passed);
        return new ReleaseCheckVO(candidate.getId(), period(candidate), candidate.getStatus(),
                passed, checks, impacts);
    }

    private List<ReleaseCheckVO.Impact> impacts(DatasetVersion baseline, DatasetVersion candidate,
                                                Long tenantId) {
        List<ReleaseCheckVO.Impact> impacts = new ArrayList<>();
        for (String code : IMPACT_METRICS) {
            impacts.add(new ReleaseCheckVO.Impact(period(candidate), code,
                    value(code, baseline == null ? null : baseline.getId(), tenantId, period(candidate)),
                    value(code, candidate.getId(), tenantId, period(candidate))));
        }
        return impacts;
    }

    private BigDecimal value(String code, Long versionId, Long tenantId, String period) {
        if (versionId == null || metricResultService == null || packBindingService == null) {
            return null;
        }
        List<PackBindingVO> active = packBindingService.list(tenantId).stream()
                .filter(binding -> STATUS_ACTIVE.equals(binding.status()))
                .toList();
        if (active.size() != 1) {
            return null;
        }
        return metricResultService.list(tenantId, active.getFirst().packCode(), code,
                        versionId, period).stream()
                .map(MetricResult::getValue)
                .findFirst()
                .orElse(null);
    }

    private DatasetVersion baseline(DatasetVersion candidate, Long tenantId) {
        return datasetVersionMapper.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getTenantId, tenantId)
                .eq(DatasetVersion::getDatasetId, candidate.getDatasetId())
                .eq(DatasetVersion::getStatus, STATUS_PUBLISHED)
                .eq(DatasetVersion::getDeleteFlag, false)
                .ne(DatasetVersion::getId, candidate.getId())
                .orderByDesc(DatasetVersion::getId)
                .last("LIMIT 1"));
    }

    private DatasetVersion require(Long versionId, Long tenantId) {
        if (versionId == null || tenantId == null) {
            throw new IllegalArgumentException("dataset version and tenant are required");
        }
        DatasetVersion version = datasetVersionMapper.selectOne(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getId, versionId)
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            throw new IllegalArgumentException("dataset version not found");
        }
        return version;
    }

    private static String period(DatasetVersion version) {
        return version.getAsOf() == null ? null
                : version.getAsOf().toString().substring(0, 7);
    }
}
