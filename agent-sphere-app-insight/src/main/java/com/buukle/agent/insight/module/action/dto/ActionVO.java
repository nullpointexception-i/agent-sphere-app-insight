package com.buukle.agent.insight.module.action.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Action item exposed to the worklist. */
public record ActionVO(
        Long id,
        Long findingId,
        Long planId,
        Long datasetVersionId,
        String title,
        String owner,
        LocalDate dueDate,
        String measure,
        String status,
        String evidenceNote,
        String verification,
        LocalDateTime createdAt,
        String decisionStatus,
        String executionStatus,
        String effectStatus,
        String baselinePeriod,
        java.math.BigDecimal baselineValue,
        String targetPeriod,
        java.math.BigDecimal targetValue,
        java.math.BigDecimal actualValue,
        String ownerDepartment,
        String sourceType) {
}
