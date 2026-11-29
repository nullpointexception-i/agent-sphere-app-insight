package com.buukle.agent.insight.module.finding.dto;

/** Rule definition exposed to the UI. */
public record RuleDefinitionVO(
        String code,
        String name,
        String grain,
        String formula,
        String ownerDepartment,
        String overlapGroup,
        String version,
        String status) {
}
