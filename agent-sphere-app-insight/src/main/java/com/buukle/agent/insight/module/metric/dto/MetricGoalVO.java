package com.buukle.agent.insight.module.metric.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Metric goal exposed to the UI. */
public record MetricGoalVO(
        Long id,
        String metricCode,
        String period,
        String department,
        BigDecimal targetValue,
        String unit,
        String source,
        String direction,
        String status,
        LocalDateTime approvedAt) {
}
