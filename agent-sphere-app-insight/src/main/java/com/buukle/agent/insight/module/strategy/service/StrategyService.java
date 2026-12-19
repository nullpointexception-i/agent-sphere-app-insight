package com.buukle.agent.insight.module.strategy.service;

import com.buukle.agent.insight.module.finding.dto.FindingVO;
import com.buukle.agent.insight.module.finding.service.FindingService;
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
    private static final String SEVERITY_HIGH = "HIGH";
    private static final String SEVERITY_MEDIUM = "MEDIUM";
    private static final String SEVERITY_LOW = "LOW";

    private final FindingService findingService;

    public StrategyService(FindingService findingService) {
        this.findingService = findingService;
    }

    public StrategyVO signals(Long datasetVersionId, Long tenantId) {
        List<StrategyVO.Signal> signals = new ArrayList<>();
        for (FindingVO finding : findingService.findings(datasetVersionId, tenantId)) {
            signals.add(new StrategyVO.Signal(code(finding.ruleId()), severity(finding),
                    finding.objectKey(), finding.amount()));
        }
        return new StrategyVO(datasetVersionId, signals);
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
