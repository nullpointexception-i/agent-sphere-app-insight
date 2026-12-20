package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.report.dto.SalesRanking;
import org.springframework.web.util.HtmlUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

/** The downloadable table has no row links, raw orders, scripts or credentials. */
final class SalesRankingHtml {
    private static final String CNY = "CNY";
    private static final String RATIO = "RATIO";

    private SalesRankingHtml() { }

    static String title(SalesRanking.Result ranking, ResourceBundle copy) {
        var rule = ranking.rule();
        return copy.getString("ranking.title").formatted(copy.getString("ranking." + rule.dimension()),
                copy.getString("ranking." + rule.metricCode()), rule.limit());
    }

    static void append(StringBuilder html, SalesRanking.Result ranking, ResourceBundle copy, int number) {
        var rule = ranking.rule();
        String title = title(ranking, copy);
        String unit = SalesRanking.REVENUE.equals(rule.metricCode()) ? CNY : RATIO;
        html.append(ReportDocument.sectionOpen(number, title)).append("<p class=\"tbl-note\">")
                .append(escape(copy.getString("ranking.version"))).append(" #").append(ranking.salesVersionId())
                .append(" · ").append(escape(copy.getString("ranking.formula." + rule.metricCode())))
                .append("</p>");
        List<SvgCharts.Bar> bars = new ArrayList<>();
        for (var group : ranking.groups()) {
            if (group.value() != null) bars.add(new SvgCharts.Bar(group.key(), group.value()));
        }
        StringBuilder svg = new StringBuilder();
        SvgCharts.rankingBars(svg, title, bars, unit, copy);
        ReportDocument.chartBox(html, title, svg.toString());
        html.append("<table><thead><tr><th>").append(escape(copy.getString("ranking." + rule.dimension())))
                .append("</th><th class=\"num\">").append(escape(copy.getString("ranking." + rule.metricCode())))
                .append("</th><th class=\"num\">").append(escape(copy.getString("ranking.gross")))
                .append("</th><th class=\"num\">").append(escape(copy.getString("ranking.refund")))
                .append("</th></tr></thead><tbody>");
        for (var group : ranking.groups()) {
            String value = group.value() == null ? copy.getString("ranking.unavailable")
                    : MetricDisplay.value(group.value(), unit, copy);
            html.append("<tr><th scope=\"row\">").append(escape(group.key())).append("</th><td class=\"num\">")
                    .append(escape(value)).append("</td><td class=\"num\">")
                    .append(escape(MetricDisplay.value(group.grossGmv(), CNY, copy))).append("</td><td class=\"num\">")
                    .append(escape(MetricDisplay.value(group.refundAmount(), CNY, copy))).append("</td></tr>");
        }
        html.append("</tbody></table>").append(ReportDocument.sectionClose());
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }
}
