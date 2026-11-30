package com.buukle.agent.insight.module.readiness.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.action.dto.ActionVO;
import com.buukle.agent.insight.module.action.service.ActionService;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.FieldMappingVO;
import com.buukle.agent.insight.module.dataset.dto.QualityCheckVO;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.dataset.service.FieldMappingService;
import com.buukle.agent.insight.module.dataset.service.QualityCheckService;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.readiness.dto.ReadinessVO;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Assesses which forecasts the current dataset can support. */
@Service
public class ReadinessService {

    private static final Set<String> REQUIRED_FIELDS = Set.of(
            "net_revenue", "gross_profit", "receivable_amount", "delivered", "on_time");
    private static final String STATUS_READY = "READY";
    private static final String STATUS_PARTIAL = "PARTIAL";
    private static final String STATUS_MISSING = "MISSING";
    private static final int MIN_HISTORY = 3;
    private static final int MIN_QUALITY_CHECKS = 1;
    private static final int MIN_CLOSED_ACTIONS = 1;
    private static final int TOTAL_DIMENSIONS = 4;

    private final DatasetVersionMapper datasetVersionMapper;
    private final DatasetService datasetService;
    private final FieldMappingService fieldMappingService;
    private final QualityCheckService qualityCheckService;
    private final FindingService findingService;
    private final ActionService actionService;

    public ReadinessService(DatasetVersionMapper datasetVersionMapper,
                            DatasetService datasetService,
                            FieldMappingService fieldMappingService,
                            QualityCheckService qualityCheckService,
                            FindingService findingService,
                            ActionService actionService) {
        this.datasetVersionMapper = datasetVersionMapper;
        this.datasetService = datasetService;
        this.fieldMappingService = fieldMappingService;
        this.qualityCheckService = qualityCheckService;
        this.findingService = findingService;
        this.actionService = actionService;
    }

    public ReadinessVO readiness(Long datasetVersionId, Long tenantId) {
        DatasetVersion version = datasetVersionMapper.selectOne(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getId, datasetVersionId)
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            throw new IllegalArgumentException("dataset version not found");
        }
        List<ReadinessVO.Dimension> dimensions = new ArrayList<>();
        List<String> gaps = new ArrayList<>();

        List<DatasetVersionVO> history = datasetService.versions(tenantId, version.getDatasetId());
        String historyStatus = history.size() >= MIN_HISTORY ? STATUS_READY
                : history.isEmpty() ? STATUS_MISSING : STATUS_PARTIAL;
        dimensions.add(new ReadinessVO.Dimension("HISTORY", historyStatus,
                "versions=" + history.size()));
        if (!STATUS_READY.equals(historyStatus)) {
            gaps.add("HISTORY_PERIODS");
        }

        List<FieldMappingVO> mappings = fieldMappingService.list(datasetVersionId, tenantId);
        Set<String> fields = mappings.stream()
                .map(FieldMappingVO::semanticField)
                .collect(Collectors.toSet());
        long covered = REQUIRED_FIELDS.stream().filter(fields::contains).count();
        String coverageStatus = covered == REQUIRED_FIELDS.size() ? STATUS_READY
                : covered == 0 ? STATUS_MISSING : STATUS_PARTIAL;
        dimensions.add(new ReadinessVO.Dimension("COVERAGE", coverageStatus,
                "fields=" + covered + "/" + REQUIRED_FIELDS.size()));
        if (!STATUS_READY.equals(coverageStatus)) {
            gaps.add("FIELD_COVERAGE");
        }

        List<QualityCheckVO> checks = qualityCheckService.latest(datasetVersionId, tenantId);
        String qualityStatus = checks.isEmpty() ? STATUS_MISSING
                : checks.stream().anyMatch(check -> "WARN".equalsIgnoreCase(check.status()))
                ? STATUS_PARTIAL : STATUS_READY;
        dimensions.add(new ReadinessVO.Dimension("QUALITY", qualityStatus,
                "checks=" + checks.size()));
        if (!STATUS_READY.equals(qualityStatus)) {
            gaps.add("QUALITY_CHECKS");
        }

        int findings = findingService.findings(datasetVersionId, tenantId).size();
        List<ActionVO> actions = actionService.list(tenantId, null).stream()
                .filter(action -> datasetVersionId.equals(action.datasetVersionId()))
                .toList();
        long closed = actions.stream()
                .filter(action -> ActionService.STATUS_CLOSED.equals(action.status()))
                .count();
        String validationStatus = findings == 0 ? STATUS_PARTIAL
                : closed > 0 ? STATUS_READY : STATUS_PARTIAL;
        dimensions.add(new ReadinessVO.Dimension("VALIDATION", validationStatus,
                "findings=" + findings + ",closed=" + closed));
        if (!STATUS_READY.equals(validationStatus)) {
            gaps.add("VALIDATION_RECORDS");
        }

        long ready = dimensions.stream()
                .filter(dimension -> STATUS_READY.equals(dimension.status()))
                .count();
        int score = (int) Math.round(ready * 100.0 / TOTAL_DIMENSIONS);
        List<ReadinessVO.Capability> capabilities = new ArrayList<>();
        capabilities.add(new ReadinessVO.Capability(
                "HISTORY", history.size(), MIN_HISTORY, historyStatus));
        capabilities.add(new ReadinessVO.Capability(
                "COVERAGE", (int) covered, REQUIRED_FIELDS.size(), coverageStatus));
        capabilities.add(new ReadinessVO.Capability(
                "QUALITY", checks.size(), MIN_QUALITY_CHECKS, qualityStatus));
        capabilities.add(new ReadinessVO.Capability(
                "VALIDATION", (int) closed, MIN_CLOSED_ACTIONS, validationStatus));
        return new ReadinessVO(datasetVersionId, version.getVersion(), score,
                dimensions, capabilities, gaps);
    }
}
