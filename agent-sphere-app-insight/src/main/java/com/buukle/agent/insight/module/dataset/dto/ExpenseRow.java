package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** Only the selected ledger fields; no customer or free-text service notes. */
public record ExpenseRow(int rowNo, String subject, String type, BigDecimal amount, String serviceNo) {}
