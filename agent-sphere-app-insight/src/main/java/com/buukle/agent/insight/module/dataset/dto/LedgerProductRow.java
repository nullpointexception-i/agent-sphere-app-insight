package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** Per-product sums used by the margin bridge (sign-off month). */
public record LedgerProductRow(String product, BigDecimal qty, BigDecimal revenue,
                               BigDecimal material, BigDecimal labor, BigDecimal overhead) {
}
