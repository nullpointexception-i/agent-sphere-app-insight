package com.buukle.agent.insight.module.action.dto;

import jakarta.validation.constraints.NotBlank;

import java.time.LocalDate;

/** Creates an action item from a finding or manually. */
public record ActionCreateDTO(
        Long findingId,
        Long datasetVersionId,
        @NotBlank String title,
        String owner,
        LocalDate dueDate,
        String measure,
        String evidenceNote,
        String verification,
        Long planId) {
}
