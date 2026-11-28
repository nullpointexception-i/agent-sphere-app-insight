package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.finding.dto.FindingVO;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.metric.dto.MetricResultVO;
import com.buukle.agent.insight.module.metric.dto.OverviewVO;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Builds the first-screen overview from one imported dataset version. */
@Service
public class OverviewService {

    private static final String DATA_NATURE_EMPTY = "EMPTY";
    private static final String DATA_NATURE_IMPORTED = "IMPORTED";
    private static final int OVERVIEW_FINDING_LIMIT = 10;
    private static final List<String> METRIC_CODES = List.of("REV", "GM", "CONTRIB", "OTD", "AR");

    private final DatasetVersionMapper datasetVersionMapper;
    private final MetricQueryService metricQueryService;
    private final FindingService findingService;

    public OverviewService(DatasetVersionMapper datasetVersionMapper,
                           MetricQueryService metricQueryService,
                           FindingService findingService) {
        this.datasetVersionMapper = datasetVersionMapper;
        this.metricQueryService = metricQueryService;
        this.findingService = findingService;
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

        List<OverviewVO.MetricVO> metrics = new ArrayList<>();
        for (String code : METRIC_CODES) {
            try {
                MetricResultVO result = metricQueryService.query(code, datasetVersionId, tenantId);
                metrics.add(new OverviewVO.MetricVO(result.code(), result.unit(), result.value()));
            } catch (IllegalArgumentException ignored) {
                // A metric without a mapped field is omitted from the overview.
            }
        }

        List<OverviewVO.FindingVO> findings = findingService.findings(datasetVersionId, tenantId)
                .stream()
                .limit(OVERVIEW_FINDING_LIMIT)
                .map(item -> toFinding(item))
                .toList();
        return new OverviewVO(effectivePeriod(period, version), DATA_NATURE_IMPORTED,
                metrics, findings);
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
