package com.buukle.agent.insight.module.finding.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Rule hit computed from imported rows.
 *
 * <p>{@code id} is null until the finding is persisted by a scan.</p>
 */
public record FindingVO(
        Long id,
        String ruleId,
        String objectKey,
        BigDecimal amount,
        String status,
        String ownerDepartment,
        String ownerName,
        LocalDate dueDate,
        LocalDateTime createdAt) {
}
