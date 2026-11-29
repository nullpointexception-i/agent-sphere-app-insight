package com.buukle.agent.insight.module.report.dto;

import java.math.BigDecimal;
import java.util.List;

/** Metric and finding differences between two report snapshots. */
public record ReportCompareVO(
        ReportSummary base,
        ReportSummary target,
        List<MetricDelta> metrics,
        int baseFindingCount,
        int targetFindingCount) {

    public record ReportSummary(
            Long id,
            String period,
            String templateName,
            Integer templateVersion,
            String datasetVersion,
            List<String> sections) {
    }

    public record MetricDelta(
            String code,
            BigDecimal base,
            BigDecimal target,
            BigDecimal delta) {
    }
}
