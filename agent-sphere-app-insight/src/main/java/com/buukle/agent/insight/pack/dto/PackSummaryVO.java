package com.buukle.agent.insight.pack.dto;

/** Lightweight pack summary for menus and configuration screens. */
public record PackSummaryVO(
        String code,
        String name,
        String version,
        String compatibleCore,
        String status,
        int objectTypeCount,
        int metricCount,
        int ruleCount,
        int pageCount) {
}
