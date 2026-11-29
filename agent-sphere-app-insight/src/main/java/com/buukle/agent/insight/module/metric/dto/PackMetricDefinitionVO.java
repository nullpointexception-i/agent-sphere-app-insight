package com.buukle.agent.insight.module.metric.dto;

import java.util.List;

/** Pack metric definition exposed to the UI. */
public record PackMetricDefinitionVO(
        String code,
        String name,
        String unit,
        String aggregation,
        String formula,
        String grain,
        String timeBasis,
        String kind,
        String department,
        String definition,
        String limitations,
        List<String> tags,
        String version) {
}
