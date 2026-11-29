package com.buukle.agent.insight.module.action.dto;

import jakarta.validation.constraints.NotBlank;

import java.time.LocalDate;

public record ProposalCreateDTO(
        @NotBlank String title,
        Long findingId,
        Long scenarioId,
        String owner,
        String summary,
        LocalDate dueDate) {
}
