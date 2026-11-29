package com.buukle.agent.insight.module.metric.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/** Creates or updates a tenant metric definition. */
public record MetricDefinitionCreateDTO(
        @NotBlank String code,
        @NotBlank String name,
        String unit,
        String aggregation,
        @NotBlank String formula,
        String grain,
        String timeBasis,
        String department,
        String definition,
        String limitations,
        List<String> tags) {
}
