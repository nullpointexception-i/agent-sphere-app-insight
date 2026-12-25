package com.buukle.agent.insight.module.metric.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/** Creates a metric goal for one period. */
public record MetricGoalCreateDTO(
        @NotBlank String metricCode,
        @NotBlank String period,
        String department,
        @NotNull BigDecimal targetValue,
        String unit,
        String source,
        String direction) {
}
