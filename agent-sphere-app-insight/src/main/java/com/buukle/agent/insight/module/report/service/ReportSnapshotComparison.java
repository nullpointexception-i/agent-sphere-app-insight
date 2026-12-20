package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.report.dto.ReportCompareVO;
import com.buukle.agent.insight.module.report.dto.ReportCompareVO.MetricDelta;
import com.buukle.agent.insight.module.report.dto.ReportCompareVO.MetricReference;
import com.buukle.agent.insight.module.report.dto.ReportCompareVO.Reason;
import com.buukle.agent.insight.module.report.dto.ReportCompareVO.ReportSummary;
import com.buukle.agent.insight.module.report.dto.ReportVO;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Reads only the two stored snapshots, never the current catalog or the latest results. */
final class ReportSnapshotComparison {
    private static final List<String> DEFINITION = List.of("packCode", "metricVersion", "formulaSnapshot", "unit", "scopeType");

    private ReportSnapshotComparison() { }

    static ReportCompareVO compare(ReportVO base, JsonNode left, ReportVO target, JsonNode right) {
        var leftMetrics = metrics(left);
        var rightMetrics = metrics(right);
        var codes = new LinkedHashSet<>(leftMetrics.keySet());
        codes.addAll(rightMetrics.keySet());
        var differences = codes.stream()
                .map(code -> difference(code, leftMetrics.get(code), rightMetrics.get(code)))
                .toList();
        return new ReportCompareVO(summary(base), summary(target), differences,
                left.path("findings").size(), right.path("findings").size());
    }

    private static ReportSummary summary(ReportVO snapshot) {
        return new ReportSummary(snapshot.id(), snapshot.period(), snapshot.templateName(), snapshot.templateVersion(),
                snapshot.datasetVersion(), snapshot.sections(), snapshot.datasetVersionId(), snapshot.perspective(),
                snapshot.sectionTitles());
    }

    private static Map<String, JsonNode> metrics(JsonNode snapshot) {
        Map<String, JsonNode> byCode = new LinkedHashMap<>();
        for (JsonNode item : snapshot.path("metrics")) {
            String code = item.path("code").textValue();
            if (StringUtils.hasText(code)) byCode.put(code, item);
        }
        return byCode;
    }

    private static MetricDelta difference(String code, JsonNode left, JsonNode right) {
        BigDecimal base = amount(left);
        BigDecimal target = amount(right);
        Reason reason = null;
        if (left == null || right == null) {
            reason = Reason.MISSING_METRIC;
        } else if (base == null || target == null) {
            reason = Reason.MISSING_VALUE;
        } else if (!sameDefinition(left, right)) {
            reason = Reason.INCOMPARABLE_DEFINITION;
        }
        BigDecimal delta = reason == null ? target.subtract(base) : null;
        final String ratio = "RATIO";
        final int percentShift = 2;
        BigDecimal points = delta != null && ratio.equals(left.path("unit").textValue())
                ? delta.movePointRight(percentShift) : null;
        return new MetricDelta(code, base, target, delta, points, reference(left), reference(right), reason);
    }

    private static boolean sameDefinition(JsonNode left, JsonNode right) {
        for (String field : DEFINITION) {
            String value = left.path(field).textValue();
            if (!StringUtils.hasText(value) || !value.equals(right.path(field).textValue())) return false;
        }
        String key = left.path("scopeKey").textValue();
        return Objects.equals(key, right.path("scopeKey").textValue())
                && (StringUtils.hasText(key) || ReportPerspectiveCatalog.ENTERPRISE_SCOPE.equals(left.path("scopeType").textValue()));
    }

    private static BigDecimal amount(JsonNode metric) {
        if (metric == null || !metric.path("value").isNumber()) return null;
        String status = metric.path("status").textValue();
        return status == null || MetricResultStatus.COMPUTED.name().equals(status)
                ? metric.path("value").decimalValue() : null;
    }

    private static MetricReference reference(JsonNode metric) {
        if (metric == null) return null;
        JsonNode id = metric.path("resultId");
        return new MetricReference(id.isIntegralNumber() ? id.longValue() : null,
                metric.path("unit").textValue(), metric.path("status").textValue(),
                metric.path("metricVersion").textValue());
    }
}
