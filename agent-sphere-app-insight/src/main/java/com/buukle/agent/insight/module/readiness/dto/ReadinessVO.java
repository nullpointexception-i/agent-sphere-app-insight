package com.buukle.agent.insight.module.readiness.dto;

import java.util.List;

/** Forecast readiness based on history, coverage, quality and validation. */
public record ReadinessVO(
        Long datasetVersionId,
        String datasetVersion,
        int score,
        List<Dimension> dimensions,
        List<Capability> capabilities,
        List<String> gaps) {

    public record Dimension(
            String code,
            String status,
            String detail) {
    }

    /** Minimal capability matrix: what exists, what is needed, and the gate. */
    public record Capability(
            String code,
            int have,
            int need,
            String gate) {
    }
}
