package com.buukle.agent.insight.module.analysis.dto;

import jakarta.validation.constraints.NotBlank;

/** Saves one Ask Operations AI result. */
public record AnalysisCreateDTO(
        @NotBlank String question,
        String answer,
        Long sessionId,
        Long runId,
        Long datasetVersionId,
        String toolCalls,
        String citations) {
}
