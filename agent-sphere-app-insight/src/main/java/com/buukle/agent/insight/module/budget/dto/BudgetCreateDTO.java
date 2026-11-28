package com.buukle.agent.insight.module.budget.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/** Creates or updates a budget target. */
public record BudgetCreateDTO(
        @NotNull Integer budgetYear,
        String department,
        @NotBlank String metricCode,
        @NotNull BigDecimal targetValue,
        String remark) {
}
