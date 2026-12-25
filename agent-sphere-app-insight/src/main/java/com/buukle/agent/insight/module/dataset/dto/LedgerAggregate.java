package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** One JSONB aggregate over a ledger sheet's published rows for a business month. */
public record LedgerAggregate(long rowCount, BigDecimal sum, Long distinctCount) {
}
