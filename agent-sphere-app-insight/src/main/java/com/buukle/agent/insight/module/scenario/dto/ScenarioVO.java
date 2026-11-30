package com.buukle.agent.insight.module.scenario.dto;

import java.time.LocalDateTime;

/** Saved scenario exposed to the scenario page. */
public record ScenarioVO(
        Long id,
        String name,
        String scenarioType,
        Long datasetVersionId,
        ScenarioAssumptions assumptions,
        ScenarioResultVO result,
        String status,
        String createdByName,
        LocalDateTime createdAt) {

    public record ScenarioAssumptions(
            java.math.BigDecimal priceChangePct,
            java.math.BigDecimal volumeChangePct,
            java.math.BigDecimal costChangePct) {
    }
}
