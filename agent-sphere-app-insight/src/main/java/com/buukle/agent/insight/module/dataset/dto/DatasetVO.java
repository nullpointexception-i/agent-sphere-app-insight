package com.buukle.agent.insight.module.dataset.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Dataset with its latest version summary. */
public record DatasetVO(
        Long id,
        String name,
        String entity,
        String status,
        long versionCount,
        String latestVersion,
        String latestStatus,
        LocalDate latestAsOf,
        Long rowCount,
        LocalDateTime updatedAt) {
}
