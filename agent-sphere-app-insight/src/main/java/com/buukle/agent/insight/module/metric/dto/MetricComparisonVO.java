package com.buukle.agent.insight.module.metric.dto;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Frozen comparisons for one metric result; missing values retain an explicit reason. */
public record MetricComparisonVO(
        Point previous,
        Point yearAgo,
        Point benchmark,
        List<Point> benchmarks,
        Point target) {

    public MetricComparisonVO {
        benchmarks = benchmarks == null ? Collections.emptyList() : List.copyOf(benchmarks);
    }

    /** A historical result, formal benchmark, or approved target without row-level data. */
    public record Point(
            String period,
            String status,
            String reason,
            BigDecimal value,
            String unit,
            Long resultId,
            Long datasetVersionId,
            String datasetVersion,
            String asOf,
            String metricVersion,
            String formulaSnapshot,
            String scopeType,
            String scopeKey,
            Map<String, Long> sourceVersionIds,
            Long benchmarkId,
            String benchmarkType,
            String name,
            String source,
            String version,
            BigDecimal delta,
            BigDecimal relativeChange,
            BigDecimal percentagePoints,
            String changeReason) {

        public Point {
            sourceVersionIds = sourceVersionIds == null
                    ? Collections.emptyMap() : Map.copyOf(sourceVersionIds);
        }
    }
}
