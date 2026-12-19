package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** One normalized variable-cost account group in a confirmed expense ledger. */
public record ExpenseGroup(String category, long rowCount, BigDecimal amount) { }
