package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.Comparison;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.ComparisonPoint;
import com.buukle.agent.insight.module.report.service.ReportService.ReportMetric;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.ResourceBundle;

/** Renders frozen comparison facts without exposing row-level evidence. */
final class ComparisonHtml {
    private static final String CHANGE_REASON = "comparison.changeReason";
    private static final String DELTA = "comparison.delta";
    private static final String RATE = "comparison.rate";
    private static final String POINTS = "comparison.points";
    private static final String SOURCE = "comparison.source";
    private static final String BASIS_PREFIX = "basis.";
    private static final String COMPUTED = MetricResultStatus.COMPUTED.name();
    private static final int PLOT_START = 82;
    private static final int PLOT_WIDTH = 192;
    private static final int ROW_HEIGHT = 28;
    private static final String MARK_COLOR = "#257de0";

    private ComparisonHtml() {
    }

    static void append(StringBuilder html, ReportMetric metric, ResourceBundle copy) {
        appendBasis(html, metric, copy);
        Comparison comparison = metric.comparison();
        if (comparison == null) return;
        appendHistory(html, metric, comparison, copy);
        html.append("<h4>").append(escape(metric.code())).append(" · ")
                .append(escape(copy.getString("comparison.title"))).append("</h4>")
                .append("<table data-metric-comparison=\"").append(escape(metric.code()))
                .append("\"><thead><tr><th>").append(escape(copy.getString("comparison.kind")))
                .append("</th><th>").append(escape(copy.getString("comparison.value")))
                .append("</th><th>").append(escape(copy.getString(SOURCE)))
                .append("</th></tr></thead><tbody>");
        row(html, copy.getString("comparison.current"), metric.value(), metric.unit(), metric.asOf(),
                metric.datasetVersionId(), metric.resultId(), null, null, null, copy);
        row(html, copy.getString("comparison.previous"), comparison.previous(), copy);
        row(html, copy.getString("comparison.yearAgo"), comparison.yearAgo(), copy);
        if (comparison.benchmarks() != null && !comparison.benchmarks().isEmpty()) {
            for (ComparisonPoint benchmark : comparison.benchmarks()) {
                row(html, copy.getString("comparison.benchmark"), benchmark, copy);
            }
        } else {
            row(html, copy.getString("comparison.benchmark"), comparison.benchmark(), copy);
        }
        if (comparison.target() != null) {
            row(html, copy.getString("comparison.target"), comparison.target(), copy);
        }
        html.append("</tbody></table>");
    }

    private static void appendBasis(StringBuilder html, ReportMetric metric, ResourceBundle copy) {
        String definition = BASIS_PREFIX + metric.code();
        html.append("<p><strong>").append(escape(metric.code())).append("</strong> · ");
        if (copy.containsKey(definition)) html.append(escape(copy.getString(definition)));
        html.append(copy.getString("export.version")).append(' ').append(escape(metric.metricVersion()))
                .append(" · ").append(copy.getString("export.release")).append(" #").append(metric.datasetVersionId());
        if (metric.basis() != null && metric.basis().rowCount() != null) {
            html.append(" · ").append(copy.getString("export.rows")).append(' ').append(metric.basis().rowCount());
        }
        html.append("</p>");
    }

    private record MonthValue(String period, BigDecimal value) { }

    /** Draw only comparable months on one zero-based scale, including negative operating profit. */
    private static void appendHistory(StringBuilder html, ReportMetric metric, Comparison comparison,
                                      ResourceBundle copy) {
        if (!COMPUTED.equals(metric.status()) || metric.value() == null) return;
        List<MonthValue> months = new ArrayList<>();
        for (ComparisonPoint point : new ComparisonPoint[]{comparison.yearAgo(), comparison.previous()}) {
            if (point != null && COMPUTED.equals(point.status()) && point.value() != null
                    && point.reason() == null && Objects.equals(point.unit(), metric.unit())) {
                months.add(new MonthValue(point.period(), point.value()));
            }
        }
        if (months.isEmpty()) return;
        months.add(new MonthValue(metric.period(), metric.value()));
        BigDecimal min = months.stream().map(MonthValue::value).reduce(BigDecimal.ZERO, BigDecimal::min);
        BigDecimal max = months.stream().map(MonthValue::value).reduce(BigDecimal.ZERO, BigDecimal::max);
        BigDecimal span = max.subtract(min);
        int zero = position(BigDecimal.ZERO, min, span);
        int height = months.size() * ROW_HEIGHT;
        String title = escape(metric.code()) + " · " + copy.getString("export.history");
        html.append("<div><strong>").append(title).append("</strong></div>")
                .append("<svg role=\"img\" aria-label=\"").append(title).append("\" width=\"284\" height=\"")
                .append(height).append("\"><path stroke=\"currentColor\" opacity=\"0.4\" d=\"M")
                .append(zero).append(" 0v").append(height).append("\"/>");
        int y = ROW_HEIGHT / 2;
        for (MonthValue month : months) {
            int x = position(month.value(), min, span);
            html.append("<g transform=\"translate(0 ").append(y).append(")\"><title>")
                    .append(escape(month.period())).append(" · ").append(escape(display(month.value(), metric.unit())))
                    .append("</title><text y=\"5\" fill=\"currentColor\">").append(escape(month.period()))
                    .append("</text><path stroke=\"").append(MARK_COLOR).append("\" stroke-width=\"2\" d=\"M")
                    .append(zero).append(" 0H").append(x).append("\"/><circle r=\"5\" cx=\"").append(x)
                    .append("\" fill=\"").append(MARK_COLOR).append("\"/></g>");
            y += ROW_HEIGHT;
        }
        html.append("</svg>");
    }

    private static int position(BigDecimal value, BigDecimal min, BigDecimal span) {
        if (span.signum() == 0) return PLOT_START;
        return PLOT_START + value.subtract(min).multiply(BigDecimal.valueOf(PLOT_WIDTH))
                .divide(span, 0, RoundingMode.HALF_UP).intValueExact();
    }

    private static void row(StringBuilder html, String label, ComparisonPoint point,
                            ResourceBundle copy) {
        if (point == null) {
            html.append("<tr><th>").append(escape(label)).append("</th><td colspan=\"2\">")
                    .append(escape(copy.getString("comparison.unavailable"))).append("</td></tr>");
            return;
        }
        row(html, label, point.value(), point.unit(), point.asOf(), point.datasetVersionId(), point.resultId(),
                point.delta(), point.relativeChange(), point.percentagePoints(), copy, point.reason(),
                point.changeReason(), point.source(), point.version());
    }

    private static void row(StringBuilder html, String label, BigDecimal value, String unit, String asOf,
                            Long datasetVersionId, Long resultId, BigDecimal delta, BigDecimal relative,
                            BigDecimal points, ResourceBundle copy) {
        row(html, label, value, unit, asOf, datasetVersionId, resultId, delta, relative, points, copy,
                null, null, null, null);
    }

    private static void row(StringBuilder html, String label, BigDecimal value, String unit, String asOf,
                            Long datasetVersionId, Long resultId, BigDecimal delta, BigDecimal relative,
                            BigDecimal points, ResourceBundle copy, String reason, String changeReason,
                            String source, String version) {
        StringBuilder valueText = new StringBuilder(display(value, unit));
        if (delta != null) valueText.append(" · ").append(copy.getString(DELTA)).append(' ').append(display(delta, unit));
        if (relative != null) valueText.append(" · ").append(copy.getString(RATE)).append(' ')
                .append(percent(relative));
        if (points != null) valueText.append(" · ").append(copy.getString(POINTS)).append(' ')
                .append(points.setScale(2, RoundingMode.HALF_UP).toPlainString());
        if (reason != null && !reason.isBlank()) valueText.append(" · ").append(reason);
        if (changeReason != null && !changeReason.isBlank()) {
            valueText.append(" · ").append(copy.getString(CHANGE_REASON)).append(' ').append(changeReason);
        }
        StringBuilder sourceText = new StringBuilder();
        if (asOf != null) sourceText.append(asOf);
        if (datasetVersionId != null) appendPart(sourceText, "#" + datasetVersionId);
        if (resultId != null) appendPart(sourceText, "result #" + resultId);
        if (source != null && !source.isBlank()) appendPart(sourceText, source);
        if (version != null && !version.isBlank()) appendPart(sourceText, "v" + version);
        html.append("<tr><th>").append(escape(label)).append("</th><td>")
                .append(escape(valueText.toString())).append("</td><td>")
                .append(escape(sourceText.toString())).append("</td></tr>");
    }

    private static String display(BigDecimal value, String unit) {
        if (value == null) return "-";
        String number = new DecimalFormat("#,##0.######", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(value);
        return unit == null || unit.isBlank() ? number : number + " " + unit;
    }

    private static String percent(BigDecimal fraction) {
        return fraction.movePointRight(2).setScale(2, RoundingMode.HALF_UP).toPlainString() + "%";
    }

    private static void appendPart(StringBuilder value, String part) {
        if (!value.isEmpty()) value.append(" · ");
        value.append(part);
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }
}
