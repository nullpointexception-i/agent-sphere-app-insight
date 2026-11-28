package com.buukle.agent.insight.module.budget.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Budget target with the latest actual value and variance. */
public record BudgetVO(
        Long id,
        Integer budgetYear,
        String department,
        String metricCode,
        BigDecimal targetValue,
        BigDecimal actualValue,
        BigDecimal variance,
        Integer version,
        String status,
        String remark,
        LocalDateTime createdAt) {
}
