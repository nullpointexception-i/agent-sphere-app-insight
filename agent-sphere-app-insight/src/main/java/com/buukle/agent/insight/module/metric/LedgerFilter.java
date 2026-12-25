package com.buukle.agent.insight.module.metric;

/** A named row filter used by ledger metric formulas (text equality or inequality). */
public record LedgerFilter(String code, String column, String op, String value) {
}
