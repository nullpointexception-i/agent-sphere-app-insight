package com.buukle.agent.insight.module.report.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** The base is always the left-hand report. Only comparable results have a right-minus-left delta. */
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
            List<String> sections,
            Long datasetVersionId,
            String perspective,
            Map<String, String> sectionTitles) {
    }

    public record MetricReference(Long resultId, String unit, String status, String metricVersion) {
    }

    public enum Reason { MISSING_METRIC, MISSING_VALUE, INCOMPARABLE_DEFINITION }

    public record MetricDelta(
            String code,
            BigDecimal base,
            BigDecimal target,
            BigDecimal delta,
            BigDecimal percentagePoints,
            MetricReference baseMetric,
            MetricReference targetMetric,
            Reason reason) {
    }
}
