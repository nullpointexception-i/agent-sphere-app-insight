package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** One dimension group aggregate for a topic chart. */
public record LedgerGroup(String name, BigDecimal value) {
}
