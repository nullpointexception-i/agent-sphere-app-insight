package com.buukle.agent.insight.module.analysis.dto;

import java.time.LocalDateTime;

/** Saved analysis summary. */
public record AnalysisVO(
        Long id,
        String question,
        String answer,
        Long sessionId,
        Long runId,
        Long datasetVersionId,
        String status,
        LocalDateTime createdAt,
        String toolCalls,
        String citations) {
}
