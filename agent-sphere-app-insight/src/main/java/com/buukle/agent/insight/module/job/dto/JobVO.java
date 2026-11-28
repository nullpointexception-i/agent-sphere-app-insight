package com.buukle.agent.insight.module.job.dto;

import java.time.LocalDateTime;

/** Job state exposed to the UI. */
public record JobVO(
        Long id,
        String type,
        String status,
        Integer progress,
        String message,
        Integer attempts,
        Integer maxAttempts,
        String errorMessage,
        LocalDateTime createdAt,
        LocalDateTime startedAt,
        LocalDateTime finishedAt) {
}
