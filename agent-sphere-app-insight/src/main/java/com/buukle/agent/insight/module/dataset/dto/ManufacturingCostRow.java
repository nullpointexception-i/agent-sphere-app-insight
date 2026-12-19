package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** Original worksheet position and only the fields needed to verify the three CNY measures. */
public record ManufacturingCostRow(int rowNo, String productCode, BigDecimal materialCost, BigDecimal laborCost,
                                   BigDecimal manufacturingOverhead) {}
