package com.buukle.agent.insight.module.action.dto;

import jakarta.validation.constraints.NotBlank;

/** Changes an action lifecycle status. */
public record ActionStatusDTO(@NotBlank String status) {
}
