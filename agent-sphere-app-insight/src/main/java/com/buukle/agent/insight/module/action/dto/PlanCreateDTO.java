package com.buukle.agent.insight.module.action.dto;

import jakarta.validation.constraints.NotBlank;

public record PlanCreateDTO(
        @NotBlank String title,
        String owner,
        String period,
        String target,
        String measure,
        Long findingId) {
}
