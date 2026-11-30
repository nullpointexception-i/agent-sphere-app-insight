package com.buukle.agent.insight.module.scenario.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/** Saves a scenario with percentage assumptions. */
public record ScenarioCreateDTO(
        @NotBlank String name,
        @NotNull Long datasetVersionId,
        BigDecimal priceChangePct,
        BigDecimal volumeChangePct,
        BigDecimal costChangePct,
        String scenarioType) {
}
