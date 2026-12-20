package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.Chapter;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.ChapterStatus;
import com.buukle.agent.insight.module.report.service.ReportService.ReportMetric;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_EMPTY_BODY;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_INVALID_BODY;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_INVALID_CITATION;

/** Verifies a chapter against the immutable metric facts selected for that chapter. */
@Component
public class MonthlyNarrativeChapter {
    private static final int MAX_CONTENT = 32768;
    private static final int MAX_PARAGRAPH = 600;
    private static final String VERIFY_PREFIX = "需核实";
    private static final String SUGGEST_PREFIX = "建议";
    private static final Pattern MARKER = Pattern.compile("\\[\\[[A-Z0-9_]+]]");
    private static final Pattern PROSE = Pattern.compile("[\\p{IsHan}，。：；、？（）《》“”‘’！ ]+");
    // The closed domain vocabulary the instructions themselves introduce: the registered metric names
    // (packs/manufacturing/manifest.yaml, Han-only cores; VARIABLE_COST is also written 变动成本),
    // the attainment category noun 达成率 the metric-name guidance introduces (multiInstructions.metricNames),
    // and the registered chapter titles (outline_zh_CN.properties). These are frozen identifiers, not
    // assertions, so they are stripped token-wise before the ban scan below; a banned word next to or
    // outside a whitelisted term (毛利率上升, 增长率提升) still trips the guard. Stripping 达成率 from a
    // faithful paraphrase (销售收入达成率) leaves only domain nouns; a paraphrase that smuggles a banned
    // concept (销售目标达成率 → 销售目标) keeps tripping the unchanged ban.
    private static final List<String> DOMAIN_TERMS = List.of(
            "营业收入", "直接成本", "毛利率", "可变成本", "变动成本", "费用率", "经营利润", "客单价",
            "退款率", "复购率", "库存周转天数", "拣货准确率", "平均贡献", "销售业绩达成率", "经营利润达成率",
            "达成率",
            "经营总览", "收入与利润分解", "预算达成", "订单与用户", "库存与履约", "重点变化与建议",
            "收入与预算", "订单价值", "退款与复购", "商品贡献", "跨月复盘与建议", "成本总览",
            "料工费拆解", "成本与毛利", "库存与拣货", "异常核实与建议");
    // 「两项」 counts the prompt-introduced metric operands (两项指标/两项均…) like 「两者」; it is only
    // grounded when it refers to those operands. The model may insert closed domain modifiers between
    // the count and the operand head noun (两项预算达成指标/两项达成率结果), so a bounded modifier run is
    // allowed before the head. Entity nouns (订单/商品/客户…) are not modifiers or heads, so a fabricated
    // count of business entities (两项订单/两项预算订单/两笔订单) keeps tripping the 两(?!者) ban.
    private static final String COUNTED_OPERAND =
            "两项(?=(?:预算|达成率?|收入|利润|成本|费用|销售|经营)*(?:指标|事实|结果|数据|口径|均|已|都|[，。；、]|$))";
    // Longest-first so 经营利润达成率 is stripped before 经营利润 and no banned residue is left behind.
    private static final Pattern VOCABULARY = Pattern.compile(DOMAIN_TERMS.stream()
            .sorted(Comparator.comparingInt(String::length).reversed())
            .map(Pattern::quote)
            .collect(Collectors.joining("|")) + "|" + COUNTED_OPERAND);
    // "两者" refers to the counted metric facts the instructions introduce, and a pure logical connective
    // ("因此" = therefore) only derives a conclusion from those already-cited facts without asserting a new
    // one; any other numeric word, comparison, trend, cause or attribution term stays rejected.
    private static final Pattern UNGROUNDED = Pattern.compile(
            "[零〇二三四五六七八九十百千万亿壹贰叁肆伍陆柒捌玖拾佰仟元圆币倍折年季日率]|两(?!者)|"
                    + "上月|下月|去年|同比|环比|同期|上期|往期|历史|目标|标杆|高于|低于|超过|偏高|偏低|"
                    + "增长|增加|减少|上升|下降|下滑|趋势|上涨|下跌|改善|提升|提高|降低|持平|变动|波动|"
                    + "导致|引起|带来|造成|来自|源于|归因|得益|由于|因为|证明|表明|驱动|拉动|推动|"
                    + "部门|团队|姓名|编号|网址|已实现|已完成|已执行|已证实");
    private static final Pattern DOMAIN = Pattern.compile("指标|核算|口径|数据|本期|收入|成本|利润|费用|订单|退款|预算|库存|拣货|复购|商品");
    // Registered manifest names may carry Latin cores or qualifier parentheticals (直接成本 COGS,
    // 退款率（金额）, SKU 平均贡献); the prose contract is Han-only, so the guidance conveys the Han core.
    private static final Pattern NON_HAN = Pattern.compile("[A-Za-z0-9 ]");
    private static final Pattern QUALIFIER = Pattern.compile("（[^）]*）");
    private static final String NAME_ENTRY = "%s=%s";
    private static final String NAME_SEPARATOR = "；";
    private static final ResourceBundle COPY = ResourceBundle.getBundle("monthly", Locale.SIMPLIFIED_CHINESE);
    private final ObjectMapper json;
    private final PackRegistry packs;

    public MonthlyNarrativeChapter(ObjectMapper json, PackRegistry packs) {
        this.json = json.copy().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
        this.packs = packs;
    }

    // String-only contract fields reach the model; comparisons render server-side from the frozen metrics.
    record MetricCitation(String metricCode, String resultId, String metricVersion, String datasetVersionId,
                          String period, String asOf, String scope, String status, String reason,
                          String value, String unit) { }

    record Input(String section, List<MetricCitation> citations, String instructions) { }

    Input input(String section, List<ReportMetric> metrics) {
        return new Input(section, metrics.stream().map(this::citation).toList(),
                COPY.getString("multiInstructions") + metricNames(metrics));
    }

    // F14: the citation contract carries only the English metricCode, so the instructions must convey
    // the registered Chinese name of every cited metric and pin its verbatim use; otherwise the model
    // translates the code itself and faithful attainment paraphrases trip the unchanged 率 ban. The
    // mapping is closed: names come only from the pack manifest of the cited facts, never from the
    // model. The citation payload itself stays unchanged.
    private String metricNames(List<ReportMetric> metrics) {
        Map<String, String> names = new LinkedHashMap<>();
        for (ReportMetric metric : metrics) {
            String name = registeredName(metric);
            if (StringUtils.hasText(name)) names.putIfAbsent(metric.code(), name);
        }
        if (names.isEmpty()) return "";
        String list = names.entrySet().stream()
                .map(entry -> String.format(NAME_ENTRY, entry.getKey(), entry.getValue()))
                .collect(Collectors.joining(NAME_SEPARATOR));
        return String.format(COPY.getString("multiInstructions.metricNames"), list);
    }

    private String registeredName(ReportMetric metric) {
        PackManifest manifest = packs.get(metric.packCode());
        if (manifest == null) return null;
        return manifest.metrics().stream()
                .filter(item -> item.code().equals(metric.code()))
                .findFirst()
                .map(item -> hanCore(item.name()))
                .orElse(null);
    }

    private static String hanCore(String name) {
        return name == null ? null : NON_HAN.matcher(QUALIFIER.matcher(name).replaceAll("")).replaceAll("");
    }

    Chapter verify(Input input, String content) {
        if (!StringUtils.hasText(content) || content.length() > MAX_CONTENT) {
            throw new ChapterFailure(StringUtils.hasText(content) ? AS_INVALID_BODY : AS_EMPTY_BODY);
        }
        JsonNode body;
        try {
            body = json.readTree(content);
        } catch (JsonProcessingException invalid) {
            throw new ChapterFailure(AS_INVALID_BODY);
        }
        String analysis = paragraph(body, "analysis");
        String verification = paragraph(body, "verification");
        String recommendation = paragraph(body, "recommendation");
        if (body.size() != 4 || !json.valueToTree(input.citations()).equals(body.path("citations")
                ) || !verification.startsWith(VERIFY_PREFIX) || !recommendation.startsWith(SUGGEST_PREFIX)
                || !markersMatch(input.citations(), analysis) || !safeProse(stripMarkers(analysis))
                || !safeProse(verification) || !safeProse(recommendation)) {
            if (!json.valueToTree(input.citations()).equals(body.path("citations"))) {
                throw new ChapterFailure(AS_INVALID_CITATION);
            }
            throw new ChapterFailure(AS_INVALID_BODY);
        }
        return new Chapter(ChapterStatus.VERIFIED, analysis, verification, recommendation, null);
    }

    private MetricCitation citation(ReportMetric metric) {
        return new MetricCitation(metric.code(), string(metric.resultId()), metric.metricVersion(),
                string(metric.datasetVersionId()), metric.period(), metric.asOf(), metric.scopeType(),
                metric.status(), metric.reason(), decimal(metric.value()), metric.unit());
    }

    private static String string(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String decimal(BigDecimal value) {
        return value == null ? null : value.stripTrailingZeros().toPlainString();
    }

    private static String paragraph(JsonNode body, String key) {
        String text = body.path(key).textValue();
        if (!StringUtils.hasText(text)) throw new ChapterFailure(AS_EMPTY_BODY);
        if (text.length() > MAX_PARAGRAPH) throw new ChapterFailure(AS_INVALID_BODY);
        return text.strip();
    }

    private static boolean markersMatch(List<MetricCitation> citations, String analysis) {
        Set<String> expected = new LinkedHashSet<>();
        for (MetricCitation citation : citations) {
            if (MetricResultStatus.COMPUTED.name().equals(citation.status()) && citation.value() != null) {
                expected.add("[[" + citation.metricCode() + "]]");
            }
        }
        var matcher = MARKER.matcher(analysis);
        Set<String> actual = new LinkedHashSet<>();
        while (matcher.find()) {
            actual.add(matcher.group());
        }
        if (!actual.equals(expected)) return false;
        for (String marker : expected) {
            if (count(analysis, marker) != 1) return false;
        }
        return true;
    }

    private static int count(String value, String token) {
        int count = 0;
        int from = 0;
        while ((from = value.indexOf(token, from)) >= 0) {
            count++;
            from += token.length();
        }
        return count;
    }

    private static String stripMarkers(String text) {
        return MARKER.matcher(text).replaceAll("");
    }

    private static boolean safeProse(String prose) {
        return PROSE.matcher(prose).matches() && DOMAIN.matcher(prose).find()
                && !UNGROUNDED.matcher(stripVocabulary(prose)).find();
    }

    // Whitelist exact domain terms before the ban patterns run, so registered names such as 毛利率 or
    // 变动成本 cannot be rejected for characters that are part of the identifier itself.
    private static String stripVocabulary(String prose) {
        return VOCABULARY.matcher(prose).replaceAll("");
    }
}
