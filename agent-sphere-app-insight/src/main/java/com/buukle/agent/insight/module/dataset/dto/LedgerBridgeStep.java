package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** One step of a margin bridge waterfall. kind: start / increase / decrease / end. */
public record LedgerBridgeStep(String label, BigDecimal value, String kind) {
}
