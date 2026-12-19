package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.Comparison;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.ComparisonPoint;
import com.buukle.agent.insight.module.report.service.ReportService.ReportMetric;
import org.springframework.web.util.HtmlUtils;

import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;

/**
 * Renders frozen comparison facts without exposing row-level evidence. A metric's full
 * evidence block (basis, chart, comparison table) appears at its first occurrence in a
 * document; later chapters get a compact reference linking back to that anchor.
 */
final class ComparisonHtml {
    private static final String CHANGE_REASON = "comparison.changeReason";
    private static final String DELTA = "comparison.delta";
    private static final String RATE = "comparison.rate";
    private static final String POINTS = "comparison.points";
    private static final String SOURCE = "comparison.source";
    private static final String BASIS_PREFIX = "basis.";
    private static final String ANCHOR_PREFIX = "m-";
    private static final String COMPUTED = MetricResultStatus.COMPUTED.name();
    private static final int POINTS_SCALE = 2;

    private ComparisonHtml() {
    }

    static void append(StringBuilder html, ReportMetric metric, ResourceBundle copy, Map<String, String> firstAnchors) {
        String existing = firstAnchors.get(metric.code());
        if (existing != null) {
            appendReference(html, metric, existing, copy);
            return;
        }
        String anchor = ANCHOR_PREFIX + metric.code();
        firstAnchors.put(metric.code(), anchor);
        html.append("<div class=\"evidence\" id=\"").append(anchor).append("\">");
        appendBasis(html, metric, copy);
        Comparison comparison = metric.comparison();
        if (comparison != null) {
            appendHistory(html, metric, comparison, copy);
        }
        appendTable(html, metric, comparison, copy);
        html.append("</div>");
    }

    private static void appendReference(StringBuilder html, ReportMetric metric, String anchor, ResourceBundle copy) {
        html.append("<p class=\"ref\"><strong>").append(escape(MetricDisplay.name(metric.code(), copy)))
                .append("</strong> · ").append(escape(MetricDisplay.value(metric.value(), metric.unit(), copy)))
                .append(" · <a href=\"#").append(anchor).append("\">")
                .append(escape(copy.getString("ref.seeFirst"))).append("</a></p>");
    }

    private static void appendBasis(StringBuilder html, ReportMetric metric, ResourceBundle copy) {
        String definition = BASIS_PREFIX + metric.code();
        html.append("<h4>").append(escape(MetricDisplay.name(metric.code(), copy)))
                .append(" <span class=\"muted\">").append(escape(metric.code())).append("</span></h4>");
        if (copy.containsKey(definition)) {
            html.append("<p>").append(escape(copy.getString(definition))).append("</p>");
        }
        StringBuilder meta = new StringBuilder();
        meta.append(copy.getString("export.version")).append(' ').append(escape(metric.metricVersion()))
                .append(" · ").append(copy.getString("export.release")).append(" #").append(metric.datasetVersionId());
        if (metric.basis() != null && metric.basis().rowCount() != null) {
            meta.append(" · ").append(copy.getString("export.rows")).append(' ').append(metric.basis().rowCount());
        }
        if (metric.resultId() != null) {
            meta.append(" · ").append(copy.getString("export.result")).append(" #").append(metric.resultId());
        }
        html.append("<p class=\"meta\">").append(meta).append("</p>");
    }

    /** Draw only comparable months on one zero-based scale, including negative operating profit. */
    private static void appendHistory(StringBuilder html, ReportMetric metric, Comparison comparison,
                                      ResourceBundle copy) {
        if (!COMPUTED.equals(metric.status()) || metric.value() == null) return;
        List<SvgCharts.Bar> bars = new ArrayList<>();
        for (ComparisonPoint point : new ComparisonPoint[]{comparison.yearAgo(), comparison.previous()}) {
            if (point != null && COMPUTED.equals(point.status()) && point.value() != null
                    && point.reason() == null && Objects.equals(point.unit(), metric.unit())) {
                bars.add(new SvgCharts.Bar(point.period(), point.value()));
            }
        }
        if (bars.isEmpty()) return;
        bars.add(new SvgCharts.Bar(metric.period(), metric.value()));
        String title = MetricDisplay.name(metric.code(), copy) + " · " + copy.getString("export.history");
        StringBuilder svg = new StringBuilder();
        SvgCharts.monthBars(svg, title, bars, metric.unit(), copy);
        ReportDocument.chartBox(html, title, svg.toString());
    }

    private static void appendTable(StringBuilder html, ReportMetric metric, Comparison comparison,
                                    ResourceBundle copy) {
        html.append("<table data-metric-comparison=\"").append(escape(metric.code()))
                .append("\"><thead><tr><th>").append(escape(copy.getString("comparison.kind")))
                .append("</th><th>").append(escape(copy.getString("comparison.value")))
                .append("</th><th>").append(escape(copy.getString(SOURCE)))
                .append("</th></tr></thead><tbody>");
        String current = MetricDisplay.value(metric.value(), metric.unit(), copy);
        if (!COMPUTED.equals(metric.status())) {
            current += " · " + MetricDisplay.status(metric.status(), copy);
        }
        html.append("<tr><th>").append(escape(copy.getString("comparison.current"))).append("</th><td>")
                .append(escape(current)).append("</td><td class=\"muted\">")
                .append(escape(sourceText(metric.asOf(), metric.datasetVersionId(), metric.resultId(), null, null)))
                .append("</td></tr>");
        if (comparison != null) {
            pointRow(html, copy.getString("comparison.previous"), comparison.previous(), copy);
            pointRow(html, copy.getString("comparison.yearAgo"), comparison.yearAgo(), copy);
            if (!comparison.benchmarks().isEmpty()) {
                for (ComparisonPoint benchmark : comparison.benchmarks()) {
                    pointRow(html, copy.getString("comparison.benchmark"), benchmark, copy);
                }
            } else {
                pointRow(html, copy.getString("comparison.benchmark"), comparison.benchmark(), copy);
            }
            pointRow(html, copy.getString("comparison.target"), comparison.target(), copy);
        }
        html.append("</tbody></table>");
    }

    private static void pointRow(StringBuilder html, String label, ComparisonPoint point, ResourceBundle copy) {
        if (point == null) {
            html.append("<tr><th>").append(escape(label)).append("</th><td colspan=\"2\">")
                    .append(escape(copy.getString("comparison.unavailable"))).append("</td></tr>");
            return;
        }
        StringBuilder valueText = new StringBuilder(MetricDisplay.value(point.value(), point.unit(), copy));
        if (!COMPUTED.equals(point.status())) {
            valueText.append(" · ").append(MetricDisplay.status(point.status(), copy));
        }
        if (point.delta() != null) {
            valueText.append(" · ").append(copy.getString(DELTA)).append(' ')
                    .append(MetricDisplay.value(point.delta(), point.unit(), copy));
        }
        if (point.relativeChange() != null) {
            valueText.append(" · ").append(copy.getString(RATE)).append(' ')
                    .append(MetricDisplay.percent(point.relativeChange()));
        }
        if (point.percentagePoints() != null) {
            valueText.append(" · ").append(copy.getString(POINTS)).append(' ')
                    .append(point.percentagePoints().setScale(POINTS_SCALE, RoundingMode.HALF_UP).toPlainString());
        }
        if (point.reason() != null && !point.reason().isBlank()) {
            valueText.append(" · ").append(MetricDisplay.reason(point.reason(), copy));
        }
        if (point.changeReason() != null && !point.changeReason().isBlank()) {
            valueText.append(" · ").append(copy.getString(CHANGE_REASON)).append(' ').append(point.changeReason());
        }
        html.append("<tr><th>").append(escape(label)).append("</th><td>")
                .append(escape(valueText.toString())).append("</td><td class=\"muted\">")
                .append(escape(sourceText(point.asOf(), point.datasetVersionId(), point.resultId(),
                        point.source(), point.version())))
                .append("</td></tr>");
    }

    private static String sourceText(String asOf, Long datasetVersionId, Long resultId, String source, String version) {
        StringBuilder text = new StringBuilder();
        if (asOf != null) text.append(asOf);
        if (datasetVersionId != null) appendPart(text, "#" + datasetVersionId);
        if (resultId != null) appendPart(text, "result #" + resultId);
        if (source != null && !source.isBlank()) appendPart(text, source);
        if (version != null && !version.isBlank()) appendPart(text, "v" + version);
        return text.toString();
    }

    private static void appendPart(StringBuilder value, String part) {
        if (!value.isEmpty()) value.append(" · ");
        value.append(part);
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }
}
