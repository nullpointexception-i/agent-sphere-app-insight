package com.buukle.agent.insight.module.metric.dto;

import java.math.BigDecimal;

/** Benchmark exposed to the UI. */
public record MetricBenchmarkVO(
        Long id,
        String metricCode,
        String scopeType,
        String scopeKey,
        String benchmarkType,
        String name,
        BigDecimal value,
        String source,
        String startPeriod,
        String endPeriod,
        String status) {
}
