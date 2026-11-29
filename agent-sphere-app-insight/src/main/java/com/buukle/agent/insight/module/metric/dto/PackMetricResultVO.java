package com.buukle.agent.insight.module.metric.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Immutable pack metric result exposed to the UI. */
public record PackMetricResultVO(
        Long id,
        String metricCode,
        String metricVersion,
        Long datasetVersionId,
        String period,
        LocalDate asOf,
        String scopeType,
        String scopeKey,
        BigDecimal value,
        String unit,
        String status,
        LocalDateTime createdAt) {
}
