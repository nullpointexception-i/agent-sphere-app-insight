package com.buukle.agent.insight.module.metric.dto;

/** Metric definition exposed to the metric page. */
public record MetricDefinitionVO(
        String code,
        String name,
        String unit,
        String aggregation,
        String source,
        String version,
        String definition,
        String limitations) {
}
