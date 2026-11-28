package com.buukle.agent.insight.module.budget.dto;

import jakarta.validation.constraints.NotBlank;

/** Moves a budget through its approval flow. */
public record BudgetStatusDTO(@NotBlank String status) {
}
