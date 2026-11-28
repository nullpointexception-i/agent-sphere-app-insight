package com.buukle.agent.insight.module.metric.dto;

import java.math.BigDecimal;
import java.util.List;

/** Metric values across dataset versions of the same dataset. */
public record MetricSeriesVO(String code, String unit, List<Point> points) {

    public record Point(String datasetVersion, String asOf, BigDecimal value) {
    }
}
