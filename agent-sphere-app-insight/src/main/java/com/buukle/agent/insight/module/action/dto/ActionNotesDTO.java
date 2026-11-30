package com.buukle.agent.insight.module.action.dto;

import jakarta.validation.constraints.NotBlank;

/** Meeting notes converted into action drafts, one per line. */
public record ActionNotesDTO(
        @NotBlank String notes,
        Long datasetVersionId) {
}
