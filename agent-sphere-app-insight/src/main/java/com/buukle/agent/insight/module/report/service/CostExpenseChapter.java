package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.report.dto.CostRanking;
import com.buukle.agent.insight.module.report.dto.ExpenseRanking;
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
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_EMPTY_BODY;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_INVALID_BODY;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_INVALID_CITATION;

/** Verifies a cost or expense chapter while keeping its ranking evidence server-resolved. */
@Component
public class CostExpenseChapter {
    private static final int MAX_CONTENT = 8192;
    private static final int MAX_PARAGRAPH = 400;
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

    String html(MonthlySnapshot snapshot) {
        var chapter = snapshot.chapter();
        var facts = snapshot.metrics();
        String title = snapshot.template().sectionTitles()
                .getOrDefault(snapshot.sections().getFirst(), COPY.getString("costExpenseTitle"));
        StringBuilder html = new StringBuilder("<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">")
                .append("<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'\">")
                .append("<title>").append(escape(title)).append("</title></head><body><article><h1>")
                .append(escape(title)).append("</h1>").append(ReportHtmlExport.draftMarker()).append("<p>")
                .append(escape(snapshot.period())).append(" · ")
                .append(COPY.getString("costExpenseScope")).append(facts.getFirst().datasetVersionId()).append("</p>");
        if (chapter.status() == ChapterStatus.VERIFIED) {
            html.append("<h2>").append(COPY.getString("analysis")).append("</h2><p>")
                    .append(escape(chapter.analysis())).append("</p><h2>")
                    .append(COPY.getString("verification")).append("</h2><p>").append(escape(chapter.verification()))
                    .append("</p><h2>").append(COPY.getString("recommendation")).append("</h2><p>")
                    .append(escape(chapter.recommendation())).append("</p>");
        } else {
            html.append("<p>").append(COPY.getString("failure")).append(escape(chapter.error())).append("</p>");
        }
        html.append("<h2>").append(COPY.getString("costExpenseBasis")).append("</h2>");
        facts.forEach(fact -> {
            html.append("<p>").append(COPY.getString("ranking." + fact.code())).append(" #")
                    .append(fact.resultId()).append(" · ").append(escape(fact.unit())).append(" · ")
                    .append(escape(decimal(fact.value()))).append(" · ").append(escape(fact.asOf())).append("</p>");
            ComparisonHtml.append(html, fact, COPY);
        });
        snapshot.costRankings().forEach(ranking -> appendCost(html, ranking));
        snapshot.expenseRankings().forEach(ranking -> appendExpense(html, ranking));
        return html.append("</article></body></html>").toString();
    }

    private static void appendCost(StringBuilder html, CostRanking.Result ranking) {
        appendHeading(html, "product", ranking.rule().metricCode(), ranking.rule().limit(), "costVersion", ranking.costVersionId());
        html.append("<table><thead><tr>");
        for (String key : List.of("product", "amount", "material", "labor", "overhead")) {
            html.append("<th>").append(COPY.getString("ranking." + key)).append("</th>");
        }
        html.append("</tr></thead><tbody>");
        ranking.groups().forEach(group -> html.append("<tr><td>").append(escape(group.key())).append("</td><td>")
                .append(escape(decimal(group.value()))).append("</td><td>")
                .append(escape(decimal(group.materialCost()))).append("</td><td>")
                .append(escape(decimal(group.laborCost()))).append("</td><td>")
                .append(escape(decimal(group.manufacturingOverhead()))).append("</td></tr>"));
        html.append("</tbody></table>");
    }

    private static void appendExpense(StringBuilder html, ExpenseRanking.Result ranking) {
        var rule = ranking.rule();
        appendHeading(html, rule.dimension(), rule.metricCode(), rule.limit(), "expenseVersion", ranking.expenseVersionId());
        html.append("<table><thead><tr><th>").append(COPY.getString("ranking." + rule.dimension()))
                .append("</th><th>").append(COPY.getString("ranking.amount")).append("</th></tr></thead><tbody>");
        ranking.groups().forEach(group -> html.append("<tr><td>").append(COPY.getString("ranking." + group.key()))
                .append("</td><td>").append(escape(decimal(group.value()))).append("</td></tr>"));
        html.append("</tbody></table>");
    }

    private static void appendHeading(StringBuilder html, String dimension, String metric, int limit,
                                      String source, long version) {
        html.append("<h3>").append(COPY.getString("ranking.title").formatted(COPY.getString("ranking." + dimension),
                COPY.getString("ranking." + metric), limit)).append("</h3><p>")
                .append(COPY.getString("ranking." + source)).append(" #").append(version).append("</p>");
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
