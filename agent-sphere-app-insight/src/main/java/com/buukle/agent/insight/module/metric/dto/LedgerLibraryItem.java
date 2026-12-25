package com.buukle.agent.insight.module.metric.dto;

import java.math.BigDecimal;

/** One metric library row: definition, frozen result, formal target and personal favorite. */
public record LedgerLibraryItem(
        String code,
        String name,
        String category,
        String department,
        String definition,
        BigDecimal value,
        String unit,
        String status,
        BigDecimal priorValue,
        String direction,
        BigDecimal target,
        String targetStatus,
        BigDecimal attainment,
        boolean favorite) {
}
