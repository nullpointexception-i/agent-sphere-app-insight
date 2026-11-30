package com.buukle.agent.insight.module.action.dto;

import jakarta.validation.constraints.NotBlank;

public record PlanFeedbackDTO(
        @NotBlank String actual,
        String note) {
}
