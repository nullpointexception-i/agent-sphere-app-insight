package com.buukle.agent.insight.module.strategy.service;

import com.buukle.agent.insight.module.finding.dto.FindingVO;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.metric.dto.MetricResultVO;
import com.buukle.agent.insight.module.metric.service.MetricQueryService;
import com.buukle.agent.insight.module.strategy.dto.StrategyVO;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Turns rule hits and metric levels into prioritised strategy signals. */
@Service
public class StrategyService {

    private static final String RULE_NEGATIVE_CONTRIBUTION = "D01";
    private static final String RULE_NEGATIVE_GROSS_PROFIT = "D02";
    private static final String RULE_DELIVERY_FLAG = "D06";
    private static final BigDecimal OTD_THRESHOLD = BigDecimal.valueOf(0.9);
    private static final String SEVERITY_HIGH = "HIGH";
    private static final String SEVERITY_MEDIUM = "MEDIUM";
    private static final String SEVERITY_LOW = "LOW";

    private final FindingService findingService;
    private final MetricQueryService metricQueryService;

    public StrategyService(FindingService findingService, MetricQueryService metricQueryService) {
        this.findingService = findingService;
        this.metricQueryService = metricQueryService;
    }

    public StrategyVO signals(Long datasetVersionId, Long tenantId) {
        List<StrategyVO.Signal> signals = new ArrayList<>();
        for (FindingVO finding : findingService.findings(datasetVersionId, tenantId)) {
            signals.add(new StrategyVO.Signal(code(finding.ruleId()), severity(finding),
                    finding.objectKey(), finding.amount()));
        }
        metric("OTD", datasetVersionId, tenantId)
                .filter(value -> value.compareTo(OTD_THRESHOLD) < 0)
                .ifPresent(value -> signals.add(new StrategyVO.Signal(
                        "LOW_OTD", SEVERITY_HIGH, null, value)));
        metric("AR", datasetVersionId, tenantId)
                .filter(value -> value.compareTo(BigDecimal.ZERO) > 0)
                .ifPresent(value -> signals.add(new StrategyVO.Signal(
                        "RECEIVABLE_EXPOSURE", SEVERITY_MEDIUM, null, value)));
        return new StrategyVO(datasetVersionId, signals);
    }

    private java.util.Optional<BigDecimal> metric(String code, Long datasetVersionId, Long tenantId) {
        try {
            MetricResultVO result = metricQueryService.query(code, datasetVersionId, tenantId);
            return java.util.Optional.ofNullable(result.value());
        } catch (IllegalArgumentException e) {
            return java.util.Optional.empty();
        }
    }

    private static String code(String ruleId) {
        return switch (ruleId) {
            case RULE_NEGATIVE_CONTRIBUTION -> "NEGATIVE_CONTRIBUTION";
            case RULE_NEGATIVE_GROSS_PROFIT -> "NEGATIVE_GROSS_PROFIT";
            case RULE_DELIVERY_FLAG -> "DELIVERY_MISMATCH";
            default -> "RULE_FINDING";
        };
    }

    private static String severity(FindingVO finding) {
        if (finding.amount() == null) {
            return SEVERITY_LOW;
        }
        BigDecimal amount = finding.amount().abs();
        if (amount.compareTo(BigDecimal.valueOf(50000)) >= 0) {
            return SEVERITY_HIGH;
        }
        if (amount.compareTo(BigDecimal.valueOf(10000)) >= 0) {
            return SEVERITY_MEDIUM;
        }
        return SEVERITY_LOW;
    }
}
