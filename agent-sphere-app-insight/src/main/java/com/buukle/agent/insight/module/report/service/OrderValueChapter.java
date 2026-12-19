package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.metric.dto.PackMetricResultVO;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.Chapter;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.ChapterStatus;
import com.buukle.agent.insight.module.report.service.ReportService.ReportMetric;
import com.buukle.agent.insight.pack.PackManifest;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.regex.Pattern;

import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.*;
import static com.buukle.agent.insight.module.report.service.ReportPerspectiveCatalog.ORDER_VALUE;

/** The AS resource writes prose. Only Insight can resolve a fact marker to money, a count or a unit. */
@Component
public class OrderValueChapter {
    private static final String AOV = "AOV";
    private static final String UNIT = "CNY/ORDER";
    private static final String NET = "[[netGmv]]";
    private static final String COUNT = "[[paidOrders]]";
    private static final String VALUE = "[[orderValue]]";
    private static final String GROSS_FIELD = "gross_gmv";
    private static final String REFUND_FIELD = "refund_amount";
    private static final String ORDER_FIELD = "countDistinctPaid(order_no)";
    private static final int RATIO_SCALE = 6;
    private static final int MAX_CONTENT = 8192;
    private static final int MAX_PARAGRAPH = 400;
    private static final String VERIFY_PREFIX = "需核实";
    private static final String SUGGEST_PREFIX = "建议";
    // Numeric assertions (including units) are only valid inside the three server-resolved markers.
    private static final Pattern PROSE = Pattern.compile("[\\p{IsHan}，。：；、？（） ]+");
    // The instructions themselves introduce the sales perspective name and the two counted operands
    // ("两者" = net amount and paid order count), so that vocabulary is grounded. A pure logical or
    // arithmetic connective ("因此" = therefore) only derives a conclusion from the already-stated
    // operands and asserts no new fact, so it is grounded too; any invented number, comparison, trend,
    // cause or performance-attribution term in the same prose still trips the guard below.
    private static final Pattern UNGROUNDED = Pattern.compile(
            "[零〇二三四五六七八九十百千万亿壹贰叁肆伍陆柒捌玖拾佰仟元圆币倍折年季日率]|两(?!者)|一[笔单成]|上月|下月|去年|"
            + "同比|环比|同期|上期|往期|去年|此前|历史|预算|目标|标杆|平均水平|高于|低于|超过|低迷|偏高|偏低|"
            + "增长|增加|减少|上升|下降|下滑|趋势|上涨|下跌|改善|提升|下调|提高|降低|持平|变动|波动|"
            + "导致|引起|带来|造成|来自|源于|归因|得益|由于|因为|证明|表明|驱动|拉动|推动|是因|主因|"
            + "翻番|翻倍|拉升|激增|骤降|走强|走弱|走高|走低|较|相比|对比|涨|跌|回落|促销|营销|活动|归功|使得|"
            + "部门|团队|业绩|利润|收益|客户|姓名|编号|网址|已实现|已完成|已执行|已证实");
    private static final Pattern DOMAIN = Pattern.compile("订单|客单价|退款|净额|成交额|去重|支付|口径|商品行");
    private static final ResourceBundle COPY = ResourceBundle.getBundle("monthly", Locale.SIMPLIFIED_CHINESE);
    private final ObjectMapper json;

    public OrderValueChapter(ObjectMapper json) {
        this.json = json.copy().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    ReportMetric requireFact(PackMetricResultVO result, PackManifest pack) {
        if (!AOV.equals(result.metricCode()) || !UNIT.equals(result.unit())
                || !MetricResultStatus.COMPUTED.name().equals(result.status()) || result.value() == null
                || result.numerator() == null || result.denominator() == null || result.denominator().signum() <= 0
                || result.basis() == null || result.basis().inputs() == null || result.basis().rowCount() == null
                || result.basis().rowCount() <= 0 || !StringUtils.hasText(result.metricVersion())
                || pack.metrics().stream().noneMatch(metric -> AOV.equals(metric.code())
                        && metric.formula().equals(result.formulaSnapshot()))) {
            throw new IllegalArgumentException("no computed order value with a compatible definition and basis");
        }
        var basis = result.basis().inputs();
        BigDecimal gross = basis.get(GROSS_FIELD);
        BigDecimal refunds = basis.get(REFUND_FIELD);
        BigDecimal orders = basis.get(ORDER_FIELD);
        if (gross == null || refunds == null || orders == null || orders.stripTrailingZeros().scale() > 0
                || result.denominator().compareTo(orders) != 0
                || result.numerator().compareTo(gross.subtract(refunds)) != 0
                || result.value().compareTo(result.numerator().divide(orders, RATIO_SCALE, RoundingMode.HALF_UP)) != 0) {
            throw new IllegalArgumentException("order value conflicts with its evidence");
        }
        return new ReportMetric(result);
    }

    // The runbook contract: only these string fields reach the model. Comparisons are rendered
    // server-side from the frozen metric and must not be copied by the model.
    record Citation(String section, String metricCode, String resultId, String metricVersion, String datasetVersionId,
                    String period, String asOf, String scope, String status, String numerator, String denominator,
                    String value, String unit) { }
    record Input(Citation citation, String instructions) { }

    Input input(ReportMetric metric) {
        Citation citation = new Citation(ORDER_VALUE, metric.code(), metric.resultId().toString(), metric.metricVersion(),
                metric.datasetVersionId().toString(), metric.period(), metric.asOf(), metric.scopeType(), metric.status(),
                decimal(metric.numerator()), decimal(metric.denominator()), decimal(metric.value()), metric.unit());
        return new Input(citation, COPY.getString("instructions"));
    }

    private static String decimal(BigDecimal number) {
        return number.stripTrailingZeros().toPlainString();
    }

    Chapter verify(Input input, String content) {
        if (content.length() > MAX_CONTENT) throw new ChapterFailure(AS_INVALID_BODY);
        JsonNode body;
        try {
            body = json.readTree(content);
        } catch (JsonProcessingException invalid) {
            throw new ChapterFailure(AS_INVALID_BODY);
        }
        String analysis = paragraph(body, "analysis");
        String verification = paragraph(body, "verification");
        String recommendation = paragraph(body, "recommendation");
        if (!json.valueToTree(input.citation()).equals(body.path("citation"))) {
            throw new ChapterFailure(AS_INVALID_CITATION);
        }
        String prose = analysis.replaceFirst(Pattern.quote(NET), "").replaceFirst(Pattern.quote(COUNT), "")
                .replaceFirst(Pattern.quote(VALUE), "");
        if (body.size() != 4 || analysis.indexOf(NET) < 0 || analysis.indexOf(COUNT) <= analysis.indexOf(NET)
                || analysis.indexOf(VALUE) <= analysis.indexOf(COUNT)
                || !verification.startsWith(VERIFY_PREFIX) || !recommendation.startsWith(SUGGEST_PREFIX)
                || !safeProse(prose) || !safeProse(verification) || !safeProse(recommendation)) {
            throw new ChapterFailure(AS_INVALID_BODY);
        }
        return new Chapter(ChapterStatus.VERIFIED, analysis, verification, recommendation, null);
    }

    private static boolean safeProse(String prose) {
        return PROSE.matcher(prose).matches() && DOMAIN.matcher(prose).find() && !UNGROUNDED.matcher(prose).find();
    }

    private static String paragraph(JsonNode body, String key) {
        String text = body.path(key).textValue();
        if (!StringUtils.hasText(text)) throw new ChapterFailure(AS_EMPTY_BODY);
        if (text.length() > MAX_PARAGRAPH) throw new ChapterFailure(AS_INVALID_BODY);
        return text.strip();
    }

    String html(MonthlySnapshot snapshot) {
        var metric = snapshot.metrics().stream().filter(item -> AOV.equals(item.code())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("order value fact unavailable"));
        var chapter = snapshot.chapter();
        String title = snapshot.template().sectionTitles().getOrDefault(ORDER_VALUE, COPY.getString("title"));
        StringBuilder html = new StringBuilder("<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">")
                .append("<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'\">")
                .append("<title>").append(escape(title)).append("</title></head><body><article><h1>")
                .append(escape(title)).append("</h1>").append(ReportHtmlExport.draftMarker()).append("<p>")
                .append(COPY.getString("scope"))
                .append(" · ").append(escape(snapshot.period())).append(" · ").append(COPY.getString("asOf"))
                .append(escape(metric.asOf())).append("</p>");
        if (chapter.status() == ChapterStatus.VERIFIED) {
            html.append("<h2>").append(COPY.getString("analysis")).append("</h2><p>")
                    .append(escape(resolve(chapter.analysis(), metric))).append("</p><h2>")
                    .append(COPY.getString("verification")).append("</h2><p>").append(escape(chapter.verification()))
                    .append("</p><h2>").append(COPY.getString("recommendation")).append("</h2><p>")
                    .append(escape(chapter.recommendation())).append("</p>");
        } else {
            html.append("<p>").append(COPY.getString("failure")).append(escape(chapter.error())).append("</p>");
        }
        html.append("<h2>").append(COPY.getString("basis")).append("</h2><p>")
                .append(escape(resolve(COPY.getString("formula"), metric))).append("</p><p>")
                .append(COPY.getString("source")).append(" #").append(metric.datasetVersionId()).append(" · ")
                .append(escape(snapshot.datasetVersion())).append(" · ").append(escape(metric.code())).append(" #")
                .append(metric.resultId()).append(" · ").append(escape(metric.unit())).append(" · ")
                .append(escape(metric.packCode())).append(" v").append(escape(metric.metricVersion()))
                .append("</p>");
        ComparisonHtml.append(html, metric, COPY);
        snapshot.salesRankings().forEach(ranking -> SalesRankingHtml.append(html, ranking, COPY));
        return html.append("</article></body></html>").toString();
    }

    static String resolve(String text, ReportMetric metric) {
        var format = new DecimalFormat("#,##0.######", DecimalFormatSymbols.getInstance(Locale.ROOT));
        return text.replace(NET, COPY.getString("net") + format.format(metric.numerator()) + COPY.getString("currency"))
                .replace(COUNT, COPY.getString("paid") + format.format(metric.denominator()) + COPY.getString("orders"))
                .replace(VALUE, COPY.getString("aov") + format.format(metric.value()) + COPY.getString("unit"));
    }

    private static String escape(String text) {
        return HtmlUtils.htmlEscape(text);
    }
}
