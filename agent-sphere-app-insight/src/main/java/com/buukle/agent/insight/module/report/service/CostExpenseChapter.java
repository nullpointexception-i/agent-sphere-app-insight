package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.report.dto.CostRanking;
import com.buukle.agent.insight.module.report.dto.ExpenseRanking;
import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.Chapter;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.ChapterStatus;
import com.buukle.agent.insight.module.report.service.ReportService.ReportMetric;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_EMPTY_BODY;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_INVALID_BODY;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_INVALID_CITATION;

/** Verifies a cost or expense chapter while keeping its ranking evidence server-resolved. */
@Component
public class CostExpenseChapter {
    private static final int MAX_CONTENT = 8192;
    private static final int MAX_PARAGRAPH = 400;
    private static final String CNY = "CNY";
    private static final String PRODUCT_COLUMN = "product";
    private static final ResourceBundle COPY = ResourceBundle.getBundle("monthly", Locale.SIMPLIFIED_CHINESE);
    private final ObjectMapper json;

    public CostExpenseChapter(ObjectMapper json) {
        this.json = json.copy().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    // String-only contract fields reach the model; comparisons render server-side from the frozen metrics.
    record Citation(String section, String metricCode, String resultId, String metricVersion,
                    String datasetVersionId, String period, String asOf, String scope, String status,
                    String value, String unit) { }

    record Input(List<Citation> citation, String instructions) { }

    Input input(List<ReportMetric> facts) {
        return new Input(facts.stream().map(fact -> new Citation(section(fact), fact.code(),
                fact.resultId().toString(), fact.metricVersion(), fact.datasetVersionId().toString(), fact.period(),
                fact.asOf(), fact.scopeType(), fact.status(), decimal(fact.value()), fact.unit())).toList(),
                COPY.getString("costExpenseInstructions"));
    }

    Chapter verify(Input input, String content) {
        if (content.length() > MAX_CONTENT) throw new ChapterFailure(AS_INVALID_BODY);
        JsonNode body;
        try {
            body = json.readTree(content);
        } catch (JsonProcessingException invalid) {
            throw new ChapterFailure(AS_INVALID_BODY);
        }
        if (!json.valueToTree(input.citation()).equals(body.path("citation"))) {
            throw new ChapterFailure(AS_INVALID_CITATION);
        }
        String analysis = paragraph(body, "analysis");
        String verification = paragraph(body, "verification");
        String recommendation = paragraph(body, "recommendation");
        if (body.size() != 4 || !safe(analysis) || !safe(verification) || !safe(recommendation)
                || !verification.startsWith(COPY.getString("verificationPrefix"))
                || !recommendation.startsWith(COPY.getString("recommendationPrefix"))) {
            throw new ChapterFailure(AS_INVALID_BODY);
        }
        return new Chapter(ChapterStatus.VERIFIED, analysis, verification, recommendation, null);
    }

    String html(MonthlySnapshot snapshot, Report report) {
        var chapter = snapshot.chapter();
        var facts = snapshot.metrics();
        String title = snapshot.template().sectionTitles()
                .getOrDefault(snapshot.sections().getFirst(), COPY.getString("costExpenseTitle"));
        StringBuilder html = new StringBuilder(ReportDocument.head(title + " · " + snapshot.period()))
                .append(ReportDocument.cover(COPY.getString("cover.kicker"), title,
                        COPY.getString("cover.month") + " " + snapshot.period(),
                        ReportDocument.coverFacts(report, snapshot, COPY), ReportHtmlExport.draftMarker()))
                .append(ReportDocument.wrapOpen()).append(ReportDocument.sectionOpen(1, title))
                .append(ReportDocument.kpis(MetricDisplay.cards(facts, COPY), null));
        if (chapter.status() == ChapterStatus.VERIFIED) {
            html.append(ReportDocument.view(COPY.getString("analysis"), chapter.analysis()))
                    .append(ReportDocument.view(COPY.getString("verification"), chapter.verification()))
                    .append(ReportDocument.view(COPY.getString("recommendation"), chapter.recommendation()));
        } else {
            html.append(ReportDocument.gap(COPY.getString("failure"), chapter.error(), COPY));
        }
        html.append("<h3>").append(COPY.getString("costExpenseBasis")).append("</h3>");
        Map<String, String> anchors = new LinkedHashMap<>();
        facts.forEach(fact -> ComparisonHtml.append(html, fact, COPY, anchors));
        snapshot.costRankings().forEach(ranking -> appendCost(html, ranking));
        snapshot.expenseRankings().forEach(ranking -> appendExpense(html, ranking));
        return html.append(ReportDocument.sectionClose()).append(ReportDocument.wrapClose())
                .append(ReportDocument.documentEnd()).toString();
    }

    private static void appendCost(StringBuilder html, CostRanking.Result ranking) {
        String title = COPY.getString("ranking.title").formatted(COPY.getString("ranking.product"),
                COPY.getString("ranking." + ranking.rule().metricCode()), ranking.rule().limit());
        html.append("<h4>").append(escape(title)).append("</h4><p class=\"tbl-note\">")
                .append(COPY.getString("ranking.costVersion")).append(" #").append(ranking.costVersionId())
                .append("</p>");
        List<SvgCharts.Bar> bars = new ArrayList<>();
        ranking.groups().forEach(group -> {
            if (group.value() != null) bars.add(new SvgCharts.Bar(group.key(), group.value()));
        });
        StringBuilder svg = new StringBuilder();
        SvgCharts.rankingBars(svg, title, bars, CNY, COPY);
        ReportDocument.chartBox(html, title, svg.toString());
        html.append("<table><thead><tr>");
        for (String key : List.of(PRODUCT_COLUMN, "amount", "material", "labor", "overhead")) {
            html.append(PRODUCT_COLUMN.equals(key) ? "<th>" : "<th class=\"num\">")
                    .append(COPY.getString("ranking." + key)).append("</th>");
        }
        html.append("</tr></thead><tbody>");
        ranking.groups().forEach(group -> html.append("<tr><td>").append(escape(group.key()))
                .append("</td><td class=\"num\">").append(escape(MetricDisplay.value(group.value(), CNY, COPY)))
                .append("</td><td class=\"num\">").append(escape(MetricDisplay.value(group.materialCost(), CNY, COPY)))
                .append("</td><td class=\"num\">").append(escape(MetricDisplay.value(group.laborCost(), CNY, COPY)))
                .append("</td><td class=\"num\">")
                .append(escape(MetricDisplay.value(group.manufacturingOverhead(), CNY, COPY))).append("</td></tr>"));
        html.append("</tbody></table>");
    }

    private static void appendExpense(StringBuilder html, ExpenseRanking.Result ranking) {
        var rule = ranking.rule();
        String title = COPY.getString("ranking.title").formatted(COPY.getString("ranking." + rule.dimension()),
                COPY.getString("ranking." + rule.metricCode()), rule.limit());
        html.append("<h4>").append(escape(title)).append("</h4><p class=\"tbl-note\">")
                .append(COPY.getString("ranking.expenseVersion")).append(" #").append(ranking.expenseVersionId())
                .append("</p>");
        List<SvgCharts.Bar> bars = new ArrayList<>();
        ranking.groups().forEach(group -> {
            if (group.value() != null) bars.add(new SvgCharts.Bar(COPY.getString("ranking." + group.key()), group.value()));
        });
        StringBuilder svg = new StringBuilder();
        SvgCharts.rankingBars(svg, title, bars, CNY, COPY);
        ReportDocument.chartBox(html, title, svg.toString());
        html.append("<table><thead><tr><th>").append(COPY.getString("ranking." + rule.dimension()))
                .append("</th><th class=\"num\">").append(COPY.getString("ranking.amount"))
                .append("</th></tr></thead><tbody>");
        ranking.groups().forEach(group -> html.append("<tr><td>").append(COPY.getString("ranking." + group.key()))
                .append("</td><td class=\"num\">").append(escape(MetricDisplay.value(group.value(), CNY, COPY)))
                .append("</td></tr>"));
        html.append("</tbody></table>");
    }

    private static String section(ReportMetric fact) {
        return fact.code().equals(ExpenseRanking.VARIABLE_COST) ? "EXPENSE_STRUCTURE" : "COST_RANKING";
    }

    private static String decimal(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    private static String paragraph(JsonNode body, String key) {
        String text = body.path(key).textValue();
        if (!StringUtils.hasText(text)) throw new ChapterFailure(AS_EMPTY_BODY);
        if (text.length() > MAX_PARAGRAPH) throw new ChapterFailure(AS_INVALID_BODY);
        return text.strip();
    }

    private static boolean safe(String value) {
        return !value.contains("<script") && !value.toLowerCase(Locale.ROOT).contains("select ");
    }

    private static String escape(String text) {
        return HtmlUtils.htmlEscape(text == null ? "" : text);
    }
}
