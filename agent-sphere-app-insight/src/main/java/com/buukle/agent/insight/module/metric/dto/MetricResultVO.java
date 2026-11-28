package com.buukle.agent.insight.module.metric.dto;

import java.math.BigDecimal;

/** Executed metric result for one dataset version. */
public record MetricResultVO(
        String code,
        String unit,
        BigDecimal value,
        Long datasetVersionId,
        String datasetVersion,
        String asOf,
        long rowCount) {
}
