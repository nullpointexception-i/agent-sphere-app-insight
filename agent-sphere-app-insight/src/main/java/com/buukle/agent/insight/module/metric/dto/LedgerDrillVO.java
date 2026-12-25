package com.buukle.agent.insight.module.metric.dto;

import java.util.List;
import java.util.Map;

/** Read-only drill payload: formula text plus projected source rows. */
public record LedgerDrillVO(
        String key,
        String title,
        String formula,
        List<String> columns,
        List<Map<String, String>> rows,
        int rowCount) {
}
