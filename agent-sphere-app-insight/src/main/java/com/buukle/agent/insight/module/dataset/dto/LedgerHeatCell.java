package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** One cell of a two-dimension ratio matrix (row x column). */
public record LedgerHeatCell(String rowKey, String colKey, BigDecimal value,
                             String rowName, String colName) {
}
