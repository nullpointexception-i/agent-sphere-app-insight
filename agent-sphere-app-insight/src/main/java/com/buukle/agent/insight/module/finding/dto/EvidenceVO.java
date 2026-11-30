package com.buukle.agent.insight.module.finding.dto;

import java.time.LocalDateTime;

/** Source record attached to a finding. */
public record EvidenceVO(
        Long id,
        String sourceTable,
        String sourceObject,
        String queryRef,
        String objectType,
        String objectKey,
        String recalculation,
        LocalDateTime createdAt) {
}
