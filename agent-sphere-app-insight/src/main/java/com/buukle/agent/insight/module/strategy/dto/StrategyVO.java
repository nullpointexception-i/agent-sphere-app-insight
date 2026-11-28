package com.buukle.agent.insight.module.strategy.dto;

import java.math.BigDecimal;
import java.util.List;

/** Derived operating strategy signals from findings and metrics. */
public record StrategyVO(
        Long datasetVersionId,
        List<Signal> signals) {

    public record Signal(
            String code,
            String severity,
            String objectKey,
            BigDecimal amount) {
    }
}
