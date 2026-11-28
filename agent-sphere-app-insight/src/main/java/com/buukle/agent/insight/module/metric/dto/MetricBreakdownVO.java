package com.buukle.agent.insight.module.metric.dto;

import java.math.BigDecimal;
import java.util.List;

/** Metric values grouped by one semantic dimension. */
public record MetricBreakdownVO(
        String code,
        String unit,
        String dimension,
        List<Item> items) {

    public record Item(String objectKey, BigDecimal value) {
    }

    public record Row(String objectKey, BigDecimal numerator, BigDecimal denominator) {
    }
}
