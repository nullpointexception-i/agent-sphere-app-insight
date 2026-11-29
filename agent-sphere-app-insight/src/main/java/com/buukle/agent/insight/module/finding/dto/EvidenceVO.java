package com.buukle.agent.insight.module.finding.dto;

/** Source record attached to a finding. */
public record EvidenceVO(
        Long id,
        String sourceTable,
        String sourceObject,
        String queryRef,
        String objectType,
        String objectKey,
        String recalculation) {
}
