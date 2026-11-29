package com.buukle.agent.insight.module.finding.dto;

import java.time.LocalDateTime;

/** Summary of one rule execution. */
public record RuleRunVO(
        Long id,
        String packCode,
        Long datasetVersionId,
        String period,
        String status,
        int ruleCount,
        int findingCount,
        String message,
        LocalDateTime createdAt,
        LocalDateTime finishedAt) {
}
