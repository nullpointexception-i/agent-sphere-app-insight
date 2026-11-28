package com.buukle.agent.insight.module.action.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Action item exposed to the worklist. */
public record ActionVO(
        Long id,
        Long findingId,
        Long datasetVersionId,
        String title,
        String owner,
        LocalDate dueDate,
        String measure,
        String status,
        String evidenceNote,
        String verification,
        LocalDateTime createdAt) {
}
