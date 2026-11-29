package com.buukle.agent.insight.module.metric.dto;

import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;

/** Creates a benchmark for one metric comparison. */
public record MetricBenchmarkCreateDTO(
        @NotBlank String metricCode,
        String scopeType,
        String scopeKey,
        @NotBlank String benchmarkType,
        @NotBlank String name,
        BigDecimal value,
        String source,
        @NotBlank String startPeriod,
        String endPeriod) {
}
