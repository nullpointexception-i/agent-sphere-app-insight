package com.buukle.agent.insight.module.readiness.dto;

import java.util.List;

/** Forecast readiness based on history, coverage, quality and validation. */
public record ReadinessVO(
        Long datasetVersionId,
        String datasetVersion,
        int score,
        List<Dimension> dimensions,
        List<String> gaps) {

    public record Dimension(
            String code,
            String status,
            String detail) {
    }
}
