package com.buukle.agent.insight.module.metric.dto;

import java.math.BigDecimal;
import java.util.List;

/** A ledger metric trend across released business months. */
public record LedgerSeriesVO(String code, String unit, List<Point> points) {
    public record Point(String period, BigDecimal value, String status, Long resultId) {
    }
}
