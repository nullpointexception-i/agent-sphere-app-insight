package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.report.dto.SalesRanking;
import org.springframework.web.util.HtmlUtils;

import java.math.RoundingMode;
import java.util.ResourceBundle;

/** The downloadable table has no row links, raw orders, scripts or credentials. */
final class SalesRankingHtml {
    private static final int PERCENT_DIGITS = 2;

    private SalesRankingHtml() { }

    static void append(StringBuilder html, SalesRanking.Result ranking, ResourceBundle copy) {
        var rule = ranking.rule();
        String dimension = copy.getString("ranking." + rule.dimension());
        String metric = copy.getString("ranking." + rule.metricCode());
        html.append("<section><h2>").append(copy.getString("ranking.title").formatted(dimension, metric, rule.limit()))
                .append("</h2><p>").append(copy.getString("ranking.version")).append(" #").append(ranking.salesVersionId())
                .append(" · ").append(copy.getString("ranking.formula." + rule.metricCode()))
                .append("</p><table><thead><tr><th>").append(dimension).append("</th><th>").append(metric)
                .append("</th><th>").append(copy.getString("ranking.gross")).append("</th><th>")
                .append(copy.getString("ranking.refund")).append("</th></tr></thead><tbody>");
        for (var group : ranking.groups()) {
            String value = group.value() == null ? copy.getString("ranking.unavailable")
                    : SalesRanking.REVENUE.equals(rule.metricCode()) ? group.value().toPlainString() + copy.getString("currency")
                    : group.value().movePointRight(PERCENT_DIGITS).setScale(PERCENT_DIGITS, RoundingMode.HALF_UP) + "%";
            html.append("<tr><th scope=\"row\">").append(HtmlUtils.htmlEscape(group.key())).append("</th><td>")
                    .append(value).append("</td><td>").append(group.grossGmv().toPlainString()).append("</td><td>")
                    .append(group.refundAmount().toPlainString()).append("</td></tr>");
        }
        html.append("</tbody></table></section>");
    }
}
