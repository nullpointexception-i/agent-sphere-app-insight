package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.finding.dto.FindingVO;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.metric.dto.OverviewVO;
import com.buukle.agent.insight.pack.PackBindingService;
import com.buukle.agent.insight.pack.dto.PackBindingVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Builds the first-screen overview from one imported dataset version. */
@Service
public class OverviewService {

    private static final String DATA_NATURE_EMPTY = "EMPTY";
    private static final String DATA_NATURE_IMPORTED = "IMPORTED";
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final int OVERVIEW_FINDING_LIMIT = 10;

    private final DatasetVersionMapper datasetVersionMapper;
    private final FindingService findingService;
    private final MetricResultService packMetricResults;
    private final PackBindingService packBindings;

    public OverviewService(DatasetVersionMapper datasetVersionMapper,
                           FindingService findingService) {
        this(datasetVersionMapper, findingService, null, null);
    }

    @Autowired
    public OverviewService(DatasetVersionMapper datasetVersionMapper,
                           FindingService findingService,
                           MetricResultService packMetricResults,
                           PackBindingService packBindings) {
        this.datasetVersionMapper = datasetVersionMapper;
        this.findingService = findingService;
        this.packMetricResults = packMetricResults;
        this.packBindings = packBindings;
    }

    public OverviewVO overview(Long datasetVersionId, Long tenantId, String period) {
        if (datasetVersionId == null || tenantId == null) {
            return new OverviewVO(effectivePeriod(period, null), DATA_NATURE_EMPTY,
                    List.of(), List.of());
        }
        DatasetVersion version = datasetVersionMapper.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getId, datasetVersionId)
                .eq(DatasetVersion::getTenantId, tenantId)
                .eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            return new OverviewVO(effectivePeriod(period, null), DATA_NATURE_EMPTY,
                    List.of(), List.of());
        }

        List<OverviewVO.MetricVO> metrics = packMetricResults == null || packBindings == null
                ? List.of()
                : currentMetrics(datasetVersionId, tenantId, period, version);

        List<OverviewVO.FindingVO> findings = findingService.findings(datasetVersionId, tenantId)
                .stream()
                .limit(OVERVIEW_FINDING_LIMIT)
                .map(item -> toFinding(item))
                .toList();
        return new OverviewVO(effectivePeriod(period, version), DATA_NATURE_IMPORTED,
                metrics, findings);
    }

    private List<OverviewVO.MetricVO> currentMetrics(Long datasetVersionId, Long tenantId,
                                                      String period, DatasetVersion version) {
        if (packBindings == null || datasetVersionId == null) {
            return List.of();
        }
        List<PackBindingVO> active = packBindings.list(tenantId).stream()
                .filter(binding -> STATUS_ACTIVE.equals(binding.status()))
                .toList();
        if (active.size() != 1) {
            return List.of();
        }
        try {
            return packMetricResults.performance(tenantId, active.getFirst().packCode(),
                            datasetVersionId, effectivePeriod(period, version),
                            MetricResultService.SCOPE_ALL, null)
                    .stream()
                    .map(item -> new OverviewVO.MetricVO(item.metricCode(), item.unit(), item.value()))
                    .toList();
        } catch (IllegalArgumentException ignored) {
            return List.of();
        }
    }

    private static OverviewVO.FindingVO toFinding(FindingVO item) {
        BigDecimal amount = item.amount() == null ? BigDecimal.ZERO : item.amount();
        return new OverviewVO.FindingVO(item.ruleId(), item.objectKey(), amount, item.status());
    }

    private static String effectivePeriod(String period, DatasetVersion version) {
        if (period != null && !period.isBlank()) {
            return period.trim();
        }
        if (version != null && version.getAsOf() != null) {
            LocalDate asOf = version.getAsOf();
            return asOf.getYear() + "-" + String.format("%02d", asOf.getMonthValue());
        }
        return "";
    }
}
