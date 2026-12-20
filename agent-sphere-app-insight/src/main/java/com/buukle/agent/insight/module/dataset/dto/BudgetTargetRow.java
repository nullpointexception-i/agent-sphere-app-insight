package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** One reviewed budget target row from a confirmed monthly source. */
public record BudgetTargetRow(String metric, BigDecimal target) {
}
