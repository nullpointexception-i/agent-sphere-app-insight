package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** Per-customer margin, channel-fulfilment fee and order contribution for one month. */
public record LedgerContribRow(String customer, String name, BigDecimal margin,
                               BigDecimal fee, BigDecimal contribution) {
}
