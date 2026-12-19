package com.buukle.agent.insight.module.metric.dto;

import java.math.BigDecimal;
import java.util.List;

/** Metric values for a set of periods. */
public record PackMetricSeriesVO(
        String code,
        String name,
        String unit,
        List<Point> points) {

    public record Point(String period, BigDecimal value, Long datasetVersionId, Long resultId) {
    }
}
