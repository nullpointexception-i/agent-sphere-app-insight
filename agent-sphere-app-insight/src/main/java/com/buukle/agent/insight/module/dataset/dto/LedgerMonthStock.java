package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** One month's month-end inventory total and its slow-moving subset, in yuan. */
public record LedgerMonthStock(String month, BigDecimal inventory, BigDecimal slow) {
}
