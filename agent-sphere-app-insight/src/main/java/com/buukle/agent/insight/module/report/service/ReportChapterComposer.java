package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.pack.PackManifest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Deterministic chapter composition: frozen metrics, declarative department facts,
 * registered rule scans, landed registrations and model verification outputs are
 * assembled into chapter facts and rule-based narrative. No model involvement.
 */
@Service
public class ReportChapterComposer {

    private static final BigDecimal WAN = new BigDecimal("10000");
    private static final int MONEY_SCALE = 2;
    private static final String STATUS_COMPUTED = "COMPUTED";
    private static final String STATUS_MISSING = "MISSING_INPUT";
    private static final String MISSING_REASON = "待取数";
    private static final String UNIT_WAN = "万元";
    private static final String UNIT_PERCENT = "%";
    private static final String UNIT_RATIO = "比例";
    private static final String DIR_UP = "增加";
    private static final String DIR_DOWN = "减少";
    private static final String DIR_FLAT = "持平";
    private static final int CASH_WEEKS = 13;
    private static final String SHEET_RECEIVABLE = "月末应收账龄";
    private static final String SHEET_PAYABLE = "月末应付余额";
    private static final String SHEET_CONTRIBUTION = "订单贡献核算";
    private static final String SHEET_DELIVERY = "发货签收与物流费";
    private static final String SHEET_INSPECTION = "制程与成品检验";
    private static final String SHEET_DISPOSAL = "库存处置方案";
    private static final String SHEET_PRICE_VAR = "采购价格差异额依据";
    private static final String SHEET_ENERGY = "能源消耗";
    private static final String SHEET_FORECAST = "预测模型复算";
    private static final String SHEET_MEASURE = "改善行动跟踪";
    private static final String SHEET_SIM = "模拟改善事项";
    private static final String SHEET_GOAL = "经营目标";
    private static final String SHEET_SHORTAGE = "缺料齐套跟踪";
    private static final List<String> ISSUE_DISPLAY_ORDER = List.of(
            "D01", "D08", "D03", "D04", "D05", "D06", "D07", "D02");
    private static final List<String> ISSUE_DISTRIBUTION_ORDER = List.of(
            "D02", "D08", "D01", "D03", "D04", "D05", "D06", "D07");

    private final SpecialtyChapterAssembler specialty = new SpecialtyChapterAssembler(this);
    private final ManufacturingChapterAssembler manufacturing = new ManufacturingChapterAssembler(this);
    private final SectorChapterAssembler sector = new SectorChapterAssembler(this);

    /** Optional equality filter applied to ledger rows before aggregation. */
    public record FactFilter(String field, String value) {
        /** Null when no filter column is declared, so readers aggregate all rows. */
        public static FactFilter of(String field, String value) {
            return field == null || field.isBlank() ? null : new FactFilter(field, value);
        }
}

    /** Read access to the frozen table versions of one released month. */
    public interface FactReader {
        /** Month-scoped sum; null month reads the non-periodic archive version. */
        BigDecimal sum(String sheet, String field, String month, FactFilter filter);

        default BigDecimal sum(String sheet, String field, String month) {
            return sum(sheet, field, month, null);
        }

        List<Group> groupSum(String sheet, String groupField, String valueField, String month,
                             FactFilter filter);

        default List<Group> groupSum(String sheet, String groupField, String valueField, String month) {
            return groupSum(sheet, groupField, valueField, month, null);
        }

        List<Group> groupAbsDiff(String sheet, String groupField, String leftField, String rightField,
                                 String month, FactFilter filter);

        default List<Group> groupAbsDiff(String sheet, String groupField, String leftField,
                                         String rightField, String month) {
            return groupAbsDiff(sheet, groupField, leftField, rightField, month, null);
        }

        List<Map<String, String>> rows(String sheet, String month, FactFilter filter);

        default List<Map<String, String>> rows(String sheet, String month) {
            return rows(sheet, month, null);
        }
    }

    /** One grouped aggregate value. */
    public record Group(String name, BigDecimal value) {
    }

    private record FactParts(BigDecimal numerator, BigDecimal denominator) {
    }

    /** A frozen metric result with its month-over-month and target context. */
    public record FrozenMetric(String code, String name, BigDecimal value, String unit, String status,
                               String reason, String formulaSnapshot, BigDecimal previousValue,
                               BigDecimal targetValue, String targetDirection, String targetStatus) {
    }

    /** One month point of a metric series (null value when the month is missing). */
    public record MonthPoint(String period, BigDecimal value, String status) {
    }

    /** Everything one chapter composition may read; all inputs are frozen. */
    public record Context(String perspective, String perspectiveName, String period, List<String> months,
                          Map<String, FrozenMetric> metrics, Map<String, List<MonthPoint>> series,
                          FactReader reader, List<PackManifest.ReportRule> rules,
                          List<PackManifest.ReportFact> facts) {
    }

    /** Composed chapter: narrative strings plus the frozen presentation facts. */
    public record Composed(String headline, String analysis, String recommendation, ChapterFacts facts) {
    }

    /** Compose one chapter by its layout component key. */
    public Composed compose(Context ctx, PackManifest.ReportChapter chapter) {
        Map<String, String> params = chapter.params();
        List<ChapterFacts.Issue> issues = ruleIssues(ctx);
        if (specialty.supports(chapter.componentKey())) {
            return specialty.compose(ctx, chapter, issues);
        }
        if (manufacturing.supports(chapter.componentKey())) {
            return manufacturing.compose(ctx, chapter, issues);
        }
        if (sector.supports(chapter.componentKey())) {
            return sector.compose(ctx, chapter, issues);
        }
        ChapterFacts facts = switch (chapter.componentKey()) {
            case "dept-1" -> overview(ctx, params, issues);
            case "dept-2" -> objectAnalysis(ctx, params, issues);
            case "dept-3" -> targets(ctx, params);
            case "dept-4" -> evidence(ctx, issues);
            case "dept-5" -> measures(ctx, params);
            case "dept-6" -> followup(ctx);
            default -> generic(ctx, chapter);
        };
        String mainCode = params.getOrDefault("focusFact", "").isEmpty() ? "OP" : params.get("focusFact");
        List<ChapterFacts.Issue> narrativeIssues = "dept-4".equals(chapter.componentKey())
                ? departmentIssues(ctx, issues) : issues;
        String headline = enterpriseHeadline(ctx, chapter.componentKey(), facts)
                .orElseGet(() -> "dept_D12".equals(ctx.perspective())
                        && "dept-1".equals(chapter.componentKey())
                        ? departmentAvailabilityHeadline(ctx, facts)
                        : template(
                                params.getOrDefault("headline", "{mainLabel} {mainValue} {mainUnit}"),
                                ctx, facts, narrativeIssues, mainCode, params));
        String analysis = analysis(ctx, chapter.componentKey(), facts, narrativeIssues, params);
        String recommendation = recommendation(ctx, chapter.componentKey(), facts, narrativeIssues, params);
        return new Composed(headline, analysis, recommendation, facts);
    }

    private String departmentAvailabilityHeadline(Context ctx, ChapterFacts facts) {
        ChapterFacts.Kpi focus = facts.kpis().isEmpty() ? null : facts.kpis().getFirst();
        if (focus == null || focus.status() == null || STATUS_MISSING.equals(focus.status())) {
            return "关键系统可用性待取数";
        }
        PackManifest.ReportFact fact = fact(ctx, "d12_uptime");
        List<Group> groups = factGroups(ctx, fact);
        String lowest = groups.stream().min((left, right) -> left.value().compareTo(right.value()))
                .map(Group::name).orElse("");
        return focus.label() + " " + format(focus.value()) + focus.unit()
                + (lowest.isBlank() ? "" : "，" + lowest + " 可用率最低");
    }

    private ChapterFacts overview(Context ctx, Map<String, String> params, List<ChapterFacts.Issue> issues) {
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        boolean enterprise = "dept_D00".equals(ctx.perspective());
        if (enterprise) {
            for (String code : List.of("REV", "GM", "OP", "OP_RATE")) {
                kpis.add(metricKpi(ctx, code, null));
            }
        } else {
            List<ChapterFacts.Issue> owned = departmentIssues(ctx, issues);
            kpis.addAll(departmentOverviewKpis(ctx, params.get("focusFact"), owned));
        }
        List<ChapterFacts.RibbonItem> ribbon = ribbon(ctx, enterprise ? "OP" : null, params);
        List<ChapterFacts.Series> series = new ArrayList<>();
        if (enterprise) {
            series.add(new ChapterFacts.Series("收入、毛利与经营利润", UNIT_WAN, monthLabels(ctx),
                    List.of(named(ctx, "REV"), named(ctx, "GM"), named(ctx, "OP")), SHEET_CONTRIBUTION));
        } else {
            series.add(factTrend(ctx, params.get("focusFact")));
        }
        List<ChapterFacts.Table> tables = new ArrayList<>();
        if (enterprise) {
            tables.add(breakdownTable(ctx));
        } else {
            tables.add(factGroupTable(ctx, params.get("focusFact")));
        }
        PackManifest.ReportFact focus = fact(ctx, params.get("focusFact"));
        String source = enterprise || focus == null ? SHEET_CONTRIBUTION : focus.objectType();
        return new ChapterFacts(kpis, ribbon, series, tables, issues, List.of(), List.of(),
                sources(ctx, source));
    }

    /** Department overviews use the same prototype skeleton with department-specific facts. */
    private List<ChapterFacts.Kpi> departmentOverviewKpis(Context ctx, String focusCode,
                                                           List<ChapterFacts.Issue> issues) {
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(factKpi(ctx, focusCode));
        PackManifest.ReportFact focus = fact(ctx, focusCode);
        switch (ctx.perspective()) {
            case "dept_D02" -> {
                kpis.add(factKpi(ctx, "d02_leads"));
                kpis.add(factObjectCountKpi(ctx, focus, "投放产品数"));
                kpis.add(factExtremeKpi(ctx, focus, false, "投放产品最高项"));
            }
            case "dept_D03" -> {
                kpis.add(factObjectCountKpi(ctx, focus, "研发项目数"));
                kpis.add(issueCountKpi("pendingIssues", "待核实线索", issues));
            }
            case "dept_D04" -> {
                kpis.add(factDenominatorKpi(ctx, focus, "arrivalBatches", "到货批次", "批"));
                kpis.add(factObjectCountKpi(ctx, focus, "供应商数"));
                kpis.add(factExtremeKpi(ctx, focus, true, "供应商最低项"));
            }
            case "dept_D05" -> {
                kpis.add(signedFactKpi(ctx, "d05_forecast_bias"));
                kpis.add(absDifferenceKpi(ctx, focus, false));
                kpis.add(absDifferenceKpi(ctx, focus, true));
            }
            case "dept_D07" -> {
                kpis.add(factDenominatorKpi(ctx, focus, "inspectedQty", "投检数量", "台"));
                kpis.add(factObjectCountKpi(ctx, focus, "投检产品数"));
                kpis.add(factExtremeKpi(ctx, focus, true, "投检产品最低项"));
            }
            case "dept_D08" -> {
                kpis.add(factKpi(ctx, "d08_kwh"));
                kpis.add(factObjectCountKpi(ctx, focus, "用电产线数"));
                kpis.add(factExtremeKpi(ctx, focus, false, "用电产线最高项"));
            }
            case "dept_D09" -> {
                kpis.add(factObjectCountKpi(ctx, focus, "库存类别数"));
                kpis.add(factExtremeKpi(ctx, focus, false, "库存类别最高项"));
                kpis.add(issueCountKpi("pendingIssues", "待核实线索", issues));
            }
            case "dept_D10" -> {
                kpis.add(factKpi(ctx, "d10_ar_balance"));
                kpis.add(factObjectCountKpi(ctx, focus, "账龄区间数"));
                kpis.add(factExtremeKpi(ctx, focus, false, "账龄区间最高项"));
            }
            case "dept_D11" -> {
                kpis.add(factKpi(ctx, "d11_overtime_rate"));
                kpis.add(factObjectCountKpi(ctx, focus, "报工产线数"));
                kpis.add(factExtremeKpi(ctx, focus, false, "报工产线最高项"));
            }
            case "dept_D12" -> {
                kpis.add(factKpi(ctx, "d12_saved_hours"));
                kpis.add(factObjectCountKpi(ctx, fact(ctx, "d12_saved_hours"), "自动化任务数"));
                kpis.add(factExtremeKpi(ctx, fact(ctx, "d12_saved_hours"), false, "自动化任务最高项"));
            }
            default -> {
                // Enterprise and specialty layouts provide their own overview facts.
            }
        }
        return kpis;
    }

    private ChapterFacts.Kpi factObjectCountKpi(Context ctx, PackManifest.ReportFact fact, String label) {
        if (fact == null) return missingKpi("objectCount", label);
        List<Group> groups = factGroups(ctx, fact);
        if (groups.isEmpty()) return missingKpi(fact.code() + "_count", label);
        return new ChapterFacts.Kpi(fact.code() + "_count", label,
                BigDecimal.valueOf(groups.size()), "个", null, null, STATUS_COMPUTED, null,
                "按" + fact.groupField() + "去重计数");
    }

    private ChapterFacts.Kpi issueCountKpi(String code, String label, List<ChapterFacts.Issue> issues) {
        return new ChapterFacts.Kpi(code, label, BigDecimal.valueOf(issues.size()), "条", null, null,
                STATUS_COMPUTED, null, "按责任部门筛选后的规则命中");
    }

    private ChapterFacts.Kpi missingKpi(String code, String label) {
        return new ChapterFacts.Kpi(code, label, null, "", null, null, STATUS_MISSING, MISSING_REASON, null);
    }

    private ChapterFacts.Kpi factDenominatorKpi(Context ctx, PackManifest.ReportFact fact, String code,
                                                 String label, String unit) {
        if (fact != null && fact.agg() == PackManifest.ReportFactAgg.ROW_RATIO) {
            List<Map<String, String>> rows = ctx.reader().rows(fact.objectType(), ctx.period(), filter(fact));
            if (rows.isEmpty()) return missingKpi(code, label);
            return new ChapterFacts.Kpi(code, label, BigDecimal.valueOf(rows.size()), unit, null, null,
                    STATUS_COMPUTED, null, fact.objectType() + " matched row count");
        }
        if (fact == null || fact.fieldB() == null || fact.fieldB().isBlank()) {
            return missingKpi(code, label);
        }
        BigDecimal value = ctx.reader().sum(fact.objectType(), fact.fieldB(), ctx.period(), filter(fact));
        if (value == null) return missingKpi(code, label);
        return new ChapterFacts.Kpi(code, label, value, unit, null, null, STATUS_COMPUTED, null,
                fact.objectType() + "." + fact.fieldB());
    }

    private ChapterFacts.Kpi factExtremeKpi(Context ctx, PackManifest.ReportFact fact, boolean minimum,
                                             String label) {
        if (fact == null) return missingKpi("extreme", label);
        List<Group> groups = factGroups(ctx, fact);
        if (groups.isEmpty()) return missingKpi(fact.code() + "_extreme", label);
        Group selected = groups.getFirst();
        for (Group group : groups) {
            int comparison = group.value().compareTo(selected.value());
            if ((minimum && comparison < 0) || (!minimum && comparison > 0)) selected = group;
        }
        BigDecimal display = factDisplayValue(fact, selected.value());
        return new ChapterFacts.Kpi(fact.code() + "_extreme", label + " · " + selected.name(),
                display, factDisplayUnit(fact), null, null, STATUS_COMPUTED, null,
                "在" + fact.groupField() + "分组中取" + (minimum ? "最低" : "最高") + "值");
    }

    private ChapterFacts.Kpi signedFactKpi(Context ctx, String code) {
        PackManifest.ReportFact fact = fact(ctx, code);
        if (fact == null) return missingKpi(code, code);
        BigDecimal value = signedFactValue(ctx, fact, ctx.period());
        BigDecimal previous = signedFactValue(ctx, fact, previousMonth(ctx.period()));
        if (value == null) return missingKpi(code, fact.label());
        return new ChapterFacts.Kpi(code, fact.label(), value, UNIT_PERCENT,
                previous == null ? null : value.subtract(previous), "个百分点", STATUS_COMPUTED,
                null, "（预测数量 − 实际数量）÷ 预测数量");
    }

    private BigDecimal signedFactValue(Context ctx, PackManifest.ReportFact fact, String month) {
        List<Map<String, String>> rows = ctx.reader().rows(fact.objectType(), month, filter(fact));
        BigDecimal forecast = BigDecimal.ZERO;
        BigDecimal variance = BigDecimal.ZERO;
        boolean found = false;
        for (Map<String, String> row : rows) {
            BigDecimal predicted = num(row.get(fact.fieldA()));
            BigDecimal actual = num(row.get(fact.fieldB()));
            if (predicted == null || actual == null) continue;
            forecast = forecast.add(predicted);
            variance = variance.add(predicted.subtract(actual));
            found = true;
        }
        if (!found || forecast.signum() == 0) return null;
        return percent(variance.divide(forecast, 6, RoundingMode.HALF_UP));
    }

    private ChapterFacts.Kpi absDifferenceKpi(Context ctx, PackManifest.ReportFact fact, boolean maximum) {
        if (fact == null) return missingKpi("absoluteDeviation", maximum ? "最大偏差产品" : "绝对偏差合计");
        List<Group> groups = ctx.reader().groupAbsDiff(fact.objectType(), fact.groupField(),
                fact.fieldA(), fact.fieldB(), ctx.period(), filter(fact));
        if (groups.isEmpty()) {
            return missingKpi(fact.code() + (maximum ? "_max" : "_total"),
                    maximum ? "最大偏差产品" : "绝对偏差合计");
        }
        if (maximum) {
            Group selected = groups.stream().max((left, right) -> left.value().compareTo(right.value()))
                    .orElseThrow();
            return new ChapterFacts.Kpi(fact.code() + "_max", "最大偏差产品 · " + selected.name(),
                    selected.value(), "台", null, null, STATUS_COMPUTED, null, "逐订单行绝对偏差合计");
        }
        BigDecimal total = groups.stream().map(Group::value).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ChapterFacts.Kpi(fact.code() + "_total", "绝对偏差合计", total, "台", null, null,
                STATUS_COMPUTED, null, "逐订单行取绝对值后加总");
    }

    private ChapterFacts objectAnalysis(Context ctx, Map<String, String> params,
                                        List<ChapterFacts.Issue> issues) {
        String factCode = params.getOrDefault("fact", "");
        if (isEnterpriseProfit(ctx, factCode)) {
            return profitRevenue(ctx);
        }
        List<ChapterFacts.Kpi> kpis = factCode.isEmpty()
                ? List.of(metricKpi(ctx, "OP", null), metricKpi(ctx, "GM", null))
                : List.of(factKpi(ctx, factCode));
        List<ChapterFacts.Series> series = factCode.isEmpty()
                ? List.of(new ChapterFacts.Series("利润拆解", UNIT_WAN, monthLabels(ctx),
                        List.of(named(ctx, "REV"), named(ctx, "COGS"), named(ctx, "OP")), SHEET_CONTRIBUTION))
                : List.of(factGroupSeries(ctx, factCode));
        List<ChapterFacts.Table> tables = factCode.isEmpty()
                ? List.of(breakdownTable(ctx))
                : List.of(factGroupTable(ctx, factCode));
        List<ChapterFacts.Issue> owned = departmentIssues(ctx, issues);
        PackManifest.ReportFact fact = fact(ctx, factCode);
        String source = fact == null ? SHEET_CONTRIBUTION : fact.objectType();
        return new ChapterFacts(kpis, List.of(), series, tables, owned, List.of(), List.of(),
                sources(ctx, source));
    }

    /** Enterprise profit and revenue chapter: four headline measures plus cost detail. */
    private ChapterFacts profitRevenue(Context ctx) {
        List<ChapterFacts.Kpi> kpis = List.of(
                metricKpi(ctx, "OP", null),
                metricKpi(ctx, "OP_RATE", null),
                metricKpi(ctx, "REV", null),
                metricKpi(ctx, "COGS", null));
        List<List<String>> costRows = new ArrayList<>();
        costRows.add(List.of("销售成本", format(metricWan(ctx, "COGS"))));
        costRows.add(List.of("渠道物流售后费", format(channelFee(ctx, ctx.period()))));
        costRows.add(List.of("管理费用", format(metricWan(ctx, "ADMIN"))));
        costRows.add(List.of("研发费用", format(metricWan(ctx, "RD"))));
        List<ChapterFacts.Table> tables = List.of(new ChapterFacts.Table("成本及费用明细",
                List.of("项目", "本月"), costRows, UNIT_WAN));
        return new ChapterFacts(kpis, List.of(), List.of(), tables, List.of(), List.of(), List.of(),
                sources(ctx, SHEET_CONTRIBUTION));
    }

    private BigDecimal metricWan(Context ctx, String code) {
        FrozenMetric metric = ctx.metrics().get(code);
        return metric == null ? null : wan(metric.value());
    }

    private boolean isEnterpriseProfit(Context ctx, String factCode) {
        return "dept_D00".equals(ctx.perspective()) && (factCode == null || factCode.isEmpty());
    }

    private ChapterFacts targets(Context ctx, Map<String, String> params) {
        if ("dept_D00".equals(ctx.perspective())) {
            return enterpriseTargets(ctx);
        }
        List<ChapterFacts.Table> tables = new ArrayList<>();
        List<List<String>> goalRows = new ArrayList<>();
        String dept = ctx.perspective().startsWith("dept_") ? ctx.perspective().substring(5) : "";
        for (Map<String, String> row : ctx.reader().rows(SHEET_GOAL, null)) {
            if (dept.isEmpty() || dept.equals(row.get("责任部门编码"))) {
                goalRows.add(List.of(text(row, "指标"), text(row, "目标值"), text(row, "单位"),
                        text(row, "年度"), "年度目标"));
            }
        }
        tables.add(new ChapterFacts.Table("已登记年度目标", List.of("指标", "目标值", "单位", "年度", "类型"),
                goalRows, goalRows.isEmpty() ? "未登记年度目标，待补" : ""));
        List<List<String>> monthly = new ArrayList<>();
        tables.add(new ChapterFacts.Table("本月正式目标对照", List.of("指标", "实际", "目标", "方向", "状态"),
                monthly, monthly.isEmpty() ? "本月未设正式目标，不判达成" : ""));
        List<ChapterFacts.Kpi> kpis = List.of(factKpi(ctx, focusFactCode(ctx)));
        return new ChapterFacts(kpis, List.of(), List.of(), tables, List.of(), List.of(), List.of(),
                sources(ctx, SHEET_GOAL));
    }

    private String focusFactCode(Context ctx) {
        return switch (ctx.perspective()) {
            case "dept_D02" -> "d02_ad_cost";
            case "dept_D03" -> "d03_rd_input";
            case "dept_D04" -> "d04_arrival_otd";
            case "dept_D05" -> "d05_wape";
            case "dept_D07" -> "d07_fpy";
            case "dept_D08" -> "d08_electricity_cost";
            case "dept_D09" -> "d09_inv_snapshot";
            case "dept_D10" -> "d10_overdue";
            case "dept_D11" -> "d11_overtime";
            case "dept_D12" -> "d12_uptime";
            default -> "OP";
        };
    }

    /** Enterprise targets: two-period actuals, registered target count and review panel. */
    private ChapterFacts enterpriseTargets(Context ctx) {
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(metricKpi(ctx, "OP", null));
        kpis.add(metricKpi(ctx, "OP_RATE", null));
        List<FrozenMetric> goals = ctx.metrics().values().stream()
                .filter(metric -> metric.targetValue() != null).toList();
        long reviewed = goals.stream().filter(metric -> isReviewedTarget(metric.targetStatus())).count();
        kpis.add(countKpi("targets", "登记目标", goals.size()));
        kpis.add(countKpi("reviewed", "已复核", reviewed));

        List<List<String>> actualRows = List.of(
                twoPeriodRow(ctx.metrics().get("OP"), "经营利润", UNIT_WAN, false),
                twoPeriodRow(ctx.metrics().get("OP_RATE"), "经营利润率", UNIT_PERCENT, true));
        List<List<String>> targetRows = new ArrayList<>();
        for (FrozenMetric metric : goals) {
            targetRows.add(List.of(metric.name(), targetValueText(metric),
                    targetStatusLabel(metric.targetStatus())));
        }
        List<ChapterFacts.Table> tables = List.of(
                new ChapterFacts.Table("已登记指标 · 两期实绩",
                        List.of("指标", "本月", "上月", "差异"), actualRows, ""),
                new ChapterFacts.Table("目标与复核",
                        List.of("指标", "目标值", "状态"), targetRows, ""));
        return new ChapterFacts(kpis, List.of(), List.of(), tables, List.of(), List.of(), List.of(),
                sources(ctx, SHEET_GOAL));
    }

    private List<String> twoPeriodRow(FrozenMetric metric, String label, String unit,
                                      boolean ratio) {
        String metricLabel = label + "（" + unit + "）";
        if (metric == null) {
            return List.of(metricLabel, "—", "—", "—");
        }
        BigDecimal current = ratio ? percent(metric.value()) : wan(metric.value());
        BigDecimal previous = ratio ? percent(metric.previousValue()) : wan(metric.previousValue());
        BigDecimal difference = metric.value() == null || metric.previousValue() == null ? null
                : metric.value().subtract(metric.previousValue());
        String differenceText = format(ratio ? percent(difference) : wan(difference));
        if (ratio && difference != null) {
            differenceText += " 个百分点";
        }
        return List.of(metricLabel, format(current), format(previous), differenceText);
    }

    private String enterpriseTargetsHeadline(ChapterFacts facts) {
        ChapterFacts.Kpi targets = kpi(facts, "targets");
        long count = targets == null || targets.value() == null ? 0 : targets.value().longValue();
        return count == 0 ? "本月未登记考核目标，暂不评分"
                : "已登记 " + count + " 项目标，按复核状态检查偏差";
    }

    private java.util.Optional<String> enterpriseHeadline(Context ctx, String componentKey,
                                                         ChapterFacts facts) {
        if (!"dept_D00".equals(ctx.perspective())) return java.util.Optional.empty();
        return switch (componentKey) {
            case "dept-3" -> java.util.Optional.of(enterpriseTargetsHeadline(facts));
            case "dept-4" -> java.util.Optional.of(enterpriseEvidenceHeadline(facts));
            case "dept-5" -> java.util.Optional.of(enterpriseMeasuresHeadline(facts));
            case "dept-6" -> java.util.Optional.of(enterpriseFollowupHeadline(facts));
            default -> java.util.Optional.empty();
        };
    }

    private String targetValueText(FrozenMetric metric) {
        BigDecimal target = metric.targetValue();
        if (target == null) return "未设";
        String unit = metric.unit();
        if ("元".equals(unit)) return format(wan(target)) + " " + UNIT_WAN;
        if (UNIT_RATIO.equals(unit) || UNIT_PERCENT.equals(unit)) {
            return format(percent(target)) + " " + UNIT_PERCENT;
        }
        return format(target) + (unit == null || unit.isBlank() ? "" : " " + unit);
    }

    private boolean isReviewedTarget(String status) {
        return "APPROVED".equalsIgnoreCase(status) || "已复核".equals(status);
    }

    private String targetStatusLabel(String status) {
        if (isReviewedTarget(status)) return "已复核";
        if (status == null || status.isBlank() || "未设".equals(status)) return "未设";
        if ("DRAFT".equalsIgnoreCase(status) || "SUBMITTED".equalsIgnoreCase(status)) return "待复核";
        return status;
    }

    private boolean isEnterpriseTargets(Context ctx, String componentKey) {
        return "dept_D00".equals(ctx.perspective()) && "dept-3".equals(componentKey);
    }

    private ChapterFacts evidence(Context ctx, List<ChapterFacts.Issue> issues) {
        if ("dept_D00".equals(ctx.perspective())) return enterpriseEvidence(ctx, issues);
        List<ChapterFacts.Issue> owned = departmentIssues(ctx, issues);
        ChapterFacts.Series distribution = issueDistribution("规则命中分布", owned);
        List<List<String>> rows = new ArrayList<>();
        for (ChapterFacts.Issue issue : owned) {
            rows.add(List.of(issue.ruleCode(), issue.name(), issue.objectKey(), format(issue.observed()),
                    issue.unit(), String.join("/", issue.owners()), issue.explanation()));
        }
        ChapterFacts.Table table = new ChapterFacts.Table("需核实的问题",
                List.of("规则", "问题", "对象", "观测值", "单位", "责任部门", "口径说明"), rows,
                rows.isEmpty() ? "本期规则未命中" : "");
        return new ChapterFacts(List.of(), List.of(), owned.isEmpty() ? List.of() : List.of(distribution),
                List.of(table), owned, List.of(), List.of(), sources(ctx, SHEET_RECEIVABLE));
    }

    /** Enterprise evidence: grouped clues, two-period counts and the operating profit context. */
    private ChapterFacts enterpriseEvidence(Context ctx, List<ChapterFacts.Issue> issues) {
        String previous = previousMonth(ctx.period());
        boolean comparable = ctx.months().contains(previous);
        List<ChapterFacts.Issue> prior = comparable ? ruleIssues(ctx, previous) : List.of();
        long categories = issues.stream().map(ChapterFacts.Issue::ruleCode).distinct().count();
        long objects = issues.stream().map(ChapterFacts.Issue::objectKey).distinct().count();
        long priorCategories = prior.stream().map(ChapterFacts.Issue::ruleCode).distinct().count();
        long priorObjects = prior.stream().map(ChapterFacts.Issue::objectKey).distinct().count();
        List<ChapterFacts.Kpi> kpis = List.of(
                deltaCountKpi("pending", "待核实线索", issues.size(),
                        comparable ? (long) issues.size() - prior.size() : null, "条"),
                deltaCountKpi("categories", "问题类别", categories,
                        comparable ? categories - priorCategories : null, "类"),
                deltaCountKpi("objects", "涉及对象", objects,
                        comparable ? objects - priorObjects : null, "个"),
                metricKpi(ctx, "OP", null));
        return new ChapterFacts(kpis, List.of(), List.of(issueDistribution("线索分布", issues)),
                List.of(), issues, List.of(), List.of(), sources(ctx, SHEET_RECEIVABLE));
    }

    private ChapterFacts.Series issueDistribution(String title, List<ChapterFacts.Issue> issues) {
        Map<String, String> codes = new LinkedHashMap<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ChapterFacts.Issue issue : issues) {
            codes.putIfAbsent(issue.name(), issue.ruleCode());
            counts.merge(issue.name(), 1, Integer::sum);
        }
        List<Map.Entry<String, Integer>> ordered = new ArrayList<>(counts.entrySet());
        ordered.sort((left, right) -> {
            int count = Integer.compare(right.getValue(), left.getValue());
            if (count != 0) return count;
            return Integer.compare(distributionOrder(codes.get(left.getKey())),
                    distributionOrder(codes.get(right.getKey())));
        });
        List<String> labels = new ArrayList<>();
        List<BigDecimal> values = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : ordered) {
            labels.add(entry.getKey());
            values.add(BigDecimal.valueOf(entry.getValue()));
        }
        return new ChapterFacts.Series(title, "条", labels,
                List.of(new ChapterFacts.NamedSeries("命中", values)), null);
    }

    private int issueOrder(String ruleCode) {
        int index = ISSUE_DISPLAY_ORDER.indexOf(ruleCode);
        return index < 0 ? Integer.MAX_VALUE : index;
    }

    private int distributionOrder(String ruleCode) {
        int index = ISSUE_DISTRIBUTION_ORDER.indexOf(ruleCode);
        return index < 0 ? Integer.MAX_VALUE : index;
    }

    private ChapterFacts.Kpi deltaCountKpi(String code, String label, long count, Long delta,
                                           String unit) {
        return new ChapterFacts.Kpi(code, label, BigDecimal.valueOf(count), unit,
                delta == null ? null : BigDecimal.valueOf(delta), unit, STATUS_COMPUTED,
                null, "登记记录计数");
    }

    private ChapterFacts measures(Context ctx, Map<String, String> params) {
        List<ChapterFacts.Forecast> forecasts = forecasts(ctx);
        List<ChapterFacts.CashWeek> cash = "13w".equals(params.get("cash")) ? cashWeeks(ctx) : List.of();
        List<ChapterFacts.Table> tables = new ArrayList<>();
        tables.add(departmentMeasureTable(ctx,
                List.of("行动编码", "主责部门编码", "措施", "截止日期", "状态", "实际验证值")));
        List<ChapterFacts.Kpi> kpis = "dept_D00".equals(ctx.perspective())
                ? enterpriseMeasureKpis(ctx, forecasts) : genericMeasureKpis(forecasts);
        return new ChapterFacts(kpis, List.of(), List.of(), tables, List.of(), forecasts, cash,
                sources(ctx, SHEET_FORECAST));
    }

    private List<ChapterFacts.Kpi> genericMeasureKpis(List<ChapterFacts.Forecast> forecasts) {
        return forecasts.isEmpty() ? List.of()
                : List.of(new ChapterFacts.Kpi(forecasts.getFirst().code(),
                        forecasts.getFirst().label(), forecasts.getFirst().forecast(),
                        forecasts.getFirst().unit(), null, null, STATUS_COMPUTED, null, "模型核验表"));
    }

    private List<ChapterFacts.Kpi> enterpriseMeasureKpis(Context ctx,
                                                         List<ChapterFacts.Forecast> forecasts) {
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        for (ChapterFacts.Forecast forecast : forecasts) {
            ChapterFacts.Kpi actual = metricKpi(ctx, forecast.code(), null);
            String unit = forecastDisplayUnit(forecast.unit());
            BigDecimal expected = forecastDisplayValue(forecast.forecast(), forecast.unit());
            BigDecimal current = forecastDisplayValue(forecast.current(), forecast.unit());
            kpis.add(actual);
            kpis.add(new ChapterFacts.Kpi(forecast.code() + "_FORECAST", "下期预测", expected,
                    unit, current == null || expected == null ? null : expected.subtract(current),
                    unit, expected == null ? STATUS_MISSING : STATUS_COMPUTED, null, "模型核验表"));
        }
        return kpis;
    }

    private BigDecimal forecastDisplayValue(BigDecimal value, String unit) {
        if (value == null) return null;
        if ("元".equals(unit)) return wan(value);
        return value.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private String forecastDisplayUnit(String unit) {
        return "元".equals(unit) ? UNIT_WAN : unit == null ? "" : unit;
    }

    private String enterpriseMeasuresHeadline(ChapterFacts facts) {
        if (facts.forecasts().isEmpty()) return "下期经营预测";
        ChapterFacts.Forecast forecast = facts.forecasts().getFirst();
        String prefix = forecast.targetPeriod() == null || forecast.targetPeriod().isBlank()
                ? "下期预测" : forecast.targetPeriod() + " 预测";
        return prefix + " · " + forecast.label() + " "
                + format(forecastDisplayValue(forecast.forecast(), forecast.unit())) + " "
                + forecastDisplayUnit(forecast.unit());
    }

    ChapterFacts followup(Context ctx) {
        String previous = previousMonth(ctx.period());
        List<Map<String, String>> prior = followupRows(ctx, previous);
        List<Map<String, String>> current = followupRows(ctx, ctx.period());
        String earlier = previousMonth(previous);
        boolean comparable = ctx.months().contains(earlier);
        List<Map<String, String>> older = comparable ? followupRows(ctx, earlier) : List.of();
        long completed = completedCount(prior);
        long reviewed = reviewedCount(prior);
        List<ChapterFacts.Kpi> kpis = "dept_D00".equals(ctx.perspective())
                ? List.of(
                        deltaCountKpi("items", "上月及更早事项", prior.size(),
                                comparable ? (long) prior.size() - older.size() : null, "项"),
                        deltaCountKpi("completed", "已登记实施完成", completed,
                                comparable ? completed - completedCount(older) : null, "项"),
                        deltaCountKpi("reviews", "已登记效果复核", reviewed,
                                comparable ? reviewed - reviewedCount(older) : null, "项"),
                        deltaCountKpi("tracking", "本月跟踪事项", current.size(),
                                comparable ? (long) current.size() - prior.size() : null, "项"))
                : List.of(
                        countKpi("items", "上月及更早事项", prior.size()),
                        countKpi("completed", "已登记实施完成", completed),
                        countKpi("reviews", "已登记效果复核", reviewed));
        List<ChapterFacts.Table> tables = List.of(
                new ChapterFacts.Table("上个月说要解决的问题做了没有",
                        List.of("事项编号", "责任人", "主线", "截止日", "完成状态", "实施与验收依据"),
                        prior.stream().map(row -> List.of(text(row, "事项编号"), text(row, "责任人"),
                                text(row, "主线"), text(row, "截止日"), text(row, "执行状态"),
                                text(row, "实施证据编号"))).toList(),
                        prior.isEmpty() ? "上期无登记事项" : ""),
                new ChapterFacts.Table("做完后指标有没有改善",
                        List.of("事项编号", "指标", "基准值", "目标", "本期值", "变化", "判断"),
                        prior.stream().map(row -> List.of(text(row, "事项编号"), text(row, "指标"),
                                text(row, "基准值"), text(row, "目标"), text(row, "本期值"),
                                text(row, "变化"), text(row, "效果状态"))).toList(), ""),
                new ChapterFacts.Table("没改善的原因有什么证据",
                        List.of("事项编号", "效果状态", "证据编号"),
                        prior.stream()
                                .filter(row -> !String.valueOf(row.get("效果状态")).contains("已验证"))
                                .map(row -> List.of(text(row, "事项编号"), text(row, "效果状态"),
                                        text(row, "实施证据编号"))).toList(), ""),
                new ChapterFacts.Table("本月新增及持续事项索引",
                        List.of("事项编号", "主线", "责任人", "执行状态", "效果状态"),
                        current.stream().map(row -> List.of(text(row, "事项编号"), text(row, "主线"),
                                text(row, "责任人"), text(row, "执行状态"), text(row, "效果状态"))).toList(),
                        current.isEmpty() ? "本月无登记事项" : ""));
        return new ChapterFacts(kpis, List.of(), List.of(), tables, List.of(), List.of(), List.of(),
                sources(ctx, SHEET_SIM));
    }

    private List<Map<String, String>> followupRows(Context ctx, String month) {
        String dept = departmentCode(ctx);
        return ctx.reader().rows(SHEET_SIM, month).stream()
                .filter(row -> dept.isEmpty() || "D00".equals(dept) || dept.equals(row.get("部门编码")))
                .toList();
    }

    private long completedCount(List<Map<String, String>> rows) {
        return rows.stream().filter(row -> String.valueOf(row.get("执行状态")).contains("已实施")).count();
    }

    private long reviewedCount(List<Map<String, String>> rows) {
        return rows.stream().filter(row -> String.valueOf(row.get("效果状态")).contains("已验证")).count();
    }

    private String enterpriseFollowupHeadline(ChapterFacts facts) {
        ChapterFacts.Kpi items = kpi(facts, "items");
        long count = items == null || items.value() == null ? 0 : items.value().longValue();
        return count == 0 ? "暂无上期登记措施，暂不判断改善效果"
                : "上期 " + count + " 项措施进入本月复盘";
    }

    private String enterpriseEvidenceHeadline(ChapterFacts facts) {
        ChapterFacts.Kpi pending = kpi(facts, "pending");
        ChapterFacts.Kpi categories = kpi(facts, "categories");
        long clues = pending == null || pending.value() == null ? 0 : pending.value().longValue();
        long kinds = categories == null || categories.value() == null
                ? 0 : categories.value().longValue();
        return clues == 0 ? "本月未命中已登记的异常规则"
                : "本月有 " + clues + " 条线索待核实，涉及 " + kinds + " 类问题";
    }

    private ChapterFacts generic(Context ctx, PackManifest.ReportChapter chapter) {
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        for (String code : chapter.metricCodes()) {
            kpis.add(metricKpi(ctx, code, null));
        }
        return new ChapterFacts(kpis, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                sources(ctx, null));
    }

    private ChapterFacts.Kpi metricKpi(Context ctx, String code, String label) {
        FrozenMetric metric = ctx.metrics().get(code);
        if (metric == null) {
            return new ChapterFacts.Kpi(code, label == null ? code : label, null, UNIT_WAN, null, null,
                    STATUS_MISSING, "待取数", null);
        }
        boolean ratio = UNIT_PERCENT.equals(metric.unit()) || UNIT_RATIO.equals(metric.unit())
                || code.endsWith("_RATE");
        BigDecimal value = ratio ? percent(metric.value()) : wan(metric.value());
        BigDecimal delta = metric.previousValue() == null || metric.value() == null ? null
                : (ratio ? percent(metric.value().subtract(metric.previousValue()))
                        : wan(metric.value().subtract(metric.previousValue())));
        return new ChapterFacts.Kpi(code, label == null ? metric.name() : label, value,
                ratio ? UNIT_PERCENT : UNIT_WAN, delta, ratio ? "个百分点" : UNIT_WAN,
                metric.status(), metric.reason(), metric.formulaSnapshot());
    }

    private ChapterFacts.Kpi factKpi(Context ctx, String factCode) {
        PackManifest.ReportFact fact = fact(ctx, factCode);
        if (fact == null) {
            return missingKpi(factCode, factCode);
        }
        BigDecimal value = factValue(ctx, fact);
        BigDecimal previous = factValue(ctx, fact, previousMonth(ctx.period()));
        BigDecimal delta = value == null || previous == null ? null : value.subtract(previous);
        return new ChapterFacts.Kpi(fact.code(), fact.label(), factDisplayValue(fact, value),
                factDisplayUnit(fact), factDisplayValue(fact, delta),
                factIsRatio(fact) ? "个百分点" : factDisplayUnit(fact),
                value == null ? STATUS_MISSING : STATUS_COMPUTED,
                value == null ? MISSING_REASON : null,
                fact.objectType() + "." + fact.fieldA());
    }

    private boolean factIsRatio(PackManifest.ReportFact fact) {
        return UNIT_PERCENT.equals(fact.unit());
    }

    private boolean factIsMoney(PackManifest.ReportFact fact) {
        return "元".equals(fact.unit());
    }

    private String factDisplayUnit(PackManifest.ReportFact fact) {
        if (fact == null) return "";
        return factIsMoney(fact) ? UNIT_WAN : fact.unit();
    }

    private BigDecimal factDisplayValue(PackManifest.ReportFact fact, BigDecimal raw) {
        if (raw == null || fact == null) return raw;
        if (factIsMoney(fact)) return wan(raw);
        if (factIsRatio(fact)) return percent(raw);
        return raw.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private ChapterFacts.Kpi countKpi(String code, String label, long count) {
        return new ChapterFacts.Kpi(code, label, BigDecimal.valueOf(count), "项", null, null,
                STATUS_COMPUTED, null, "登记记录计数");
    }

    private List<ChapterFacts.RibbonItem> ribbon(Context ctx, String metricCode, Map<String, String> params) {
        List<BigDecimal> raw = new ArrayList<>();
        boolean percent = false;
        if (metricCode != null) {
            for (MonthPoint point : ctx.series().getOrDefault(metricCode, List.of())) {
                if (point.value() != null) raw.add(point.value());
            }
        } else {
            PackManifest.ReportFact fact = fact(ctx, params.get("focusFact"));
            return factRibbon(ctx, fact);
        }
        if (raw.isEmpty()) return List.of();
        // Caliber: aggregate first, round once (先汇总后取整).
        BigDecimal cumulative = raw.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal max = raw.stream().max(BigDecimal::compareTo).orElseThrow();
        BigDecimal min = raw.stream().min(BigDecimal::compareTo).orElseThrow();
        BigDecimal vsFirst = raw.getLast().subtract(raw.getFirst());
        String unit = percent ? UNIT_PERCENT : UNIT_WAN;
        return List.of(new ChapterFacts.RibbonItem("cumulative", scale(cumulative, percent), unit),
                new ChapterFacts.RibbonItem("max", scale(max, percent), unit),
                new ChapterFacts.RibbonItem("min", scale(min, percent), unit),
                new ChapterFacts.RibbonItem("vsFirst", scale(vsFirst, percent), unit));
    }

    private List<ChapterFacts.RibbonItem> factRibbon(Context ctx, PackManifest.ReportFact fact) {
        if (fact == null) return List.of();
        List<BigDecimal> raw = new ArrayList<>();
        for (String month : ctx.months()) {
            BigDecimal value = factValue(ctx, fact, month);
            if (value != null) raw.add(value);
        }
        if (raw.isEmpty()) return List.of();
        BigDecimal maximum = raw.stream().max(BigDecimal::compareTo).orElseThrow();
        BigDecimal minimum = raw.stream().min(BigDecimal::compareTo).orElseThrow();
        BigDecimal first = raw.getFirst();
        BigDecimal last = raw.getLast();
        String unit = factDisplayUnit(fact);
        String cumulativeKey = switch (fact.agg()) {
            case COMPLEMENT_RATIO -> "simpleAverage";
            case RATIO, ROW_RATIO, ABS_DIFF_RATIO, ABS_DIFF_RATIO_SELF -> "weightedRatio";
            case SUM -> "d09_inv_snapshot".equals(fact.code()) || "d10_overdue".equals(fact.code())
                    ? "closingBalance" : "cumulative";
        };
        BigDecimal cumulative = "closingBalance".equals(cumulativeKey) ? last
                : factIsRatio(fact) ? factAggregate(ctx, fact, ctx.months())
                : raw.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return List.of(
                new ChapterFacts.RibbonItem(cumulativeKey, factDisplayValue(fact, cumulative), unit),
                new ChapterFacts.RibbonItem("max", factDisplayValue(fact, maximum), unit),
                new ChapterFacts.RibbonItem("min", factDisplayValue(fact, minimum), unit),
                new ChapterFacts.RibbonItem("vsFirst", factDisplayValue(fact, last.subtract(first)), unit));
    }

    private BigDecimal scale(BigDecimal value, boolean percent) {
        return percent ? percent(value) : wan(value);
    }

    /** Engine ratios are fractions; presentation uses percent with two decimals. */
    private BigDecimal percent(BigDecimal fraction) {
        return fraction == null ? null
                : fraction.multiply(BigDecimal.valueOf(100)).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private List<String> monthLabels(Context ctx) {
        List<String> labels = new ArrayList<>();
        for (String month : ctx.months()) {
            labels.add(Integer.parseInt(month.substring(5)) + "月");
        }
        return labels;
    }

    private ChapterFacts.NamedSeries named(Context ctx, String code) {
        List<BigDecimal> values = new ArrayList<>();
        for (MonthPoint point : ctx.series().getOrDefault(code, List.of())) {
            values.add(point.value() == null ? null : wan(point.value()));
        }
        FrozenMetric metric = ctx.metrics().get(code);
        return new ChapterFacts.NamedSeries(metric == null ? code : metric.name(), values);
    }

    private ChapterFacts.Series factTrend(Context ctx, String factCode) {
        PackManifest.ReportFact fact = fact(ctx, factCode);
        List<BigDecimal> values = new ArrayList<>();
        if (fact != null) {
            for (String month : ctx.months()) {
                BigDecimal value = factValue(ctx, fact, month);
                values.add(value == null ? null : factDisplayValue(fact, value));
            }
        }
        return new ChapterFacts.Series(fact == null ? factCode : fact.label(),
                fact == null ? "" : factDisplayUnit(fact),
                monthLabels(ctx), List.of(new ChapterFacts.NamedSeries(fact == null ? factCode : fact.label(), values)),
                fact == null ? null : fact.objectType());
    }

    private ChapterFacts.Series factGroupSeries(Context ctx, String factCode) {
        PackManifest.ReportFact fact = fact(ctx, factCode);
        List<Group> groups = factGroups(ctx, fact);
        List<String> labels = new ArrayList<>();
        List<BigDecimal> values = new ArrayList<>();
        for (Group group : groups) {
            labels.add(group.name());
            values.add(factDisplayValue(fact, group.value()));
        }
        return new ChapterFacts.Series(fact.label(), factDisplayUnit(fact),
                labels, List.of(new ChapterFacts.NamedSeries(fact.label(), values)), fact.objectType());
    }

    private ChapterFacts.Table factGroupTable(Context ctx, String factCode) {
        PackManifest.ReportFact fact = fact(ctx, factCode);
        List<Group> groups = factGroups(ctx, fact);
        List<List<String>> rows = new ArrayList<>();
        for (Group group : groups) {
            rows.add(List.of(group.name(), format(factDisplayValue(fact, group.value())), factDisplayUnit(fact)));
        }
        return new ChapterFacts.Table(fact.label() + "计算来源", List.of(fact.groupField(), "数值", "单位"),
                rows, fact.objectType());
    }

    private ChapterFacts.Table breakdownTable(Context ctx) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(breakdownRow(ctx, "REV", "净收入"));
        rows.add(breakdownRow(ctx, "COGS", "销售成本"));
        rows.add(channelRow(ctx));
        rows.add(breakdownRow(ctx, "ADMIN", "管理费用"));
        rows.add(breakdownRow(ctx, "RD", "研发费用"));
        rows.add(breakdownRow(ctx, "OP", "经营利润"));
        return new ChapterFacts.Table("利润变动拆解", List.of("项目", "本月", "上月", "环比"), rows, UNIT_WAN);
    }

    private List<String> breakdownRow(Context ctx, String code, String label) {
        FrozenMetric metric = ctx.metrics().get(code);
        BigDecimal current = metric == null || metric.value() == null ? null : wan(metric.value());
        BigDecimal previous = metric == null || metric.previousValue() == null ? null : wan(metric.previousValue());
        BigDecimal delta = current == null || previous == null ? null : current.subtract(previous);
        return List.of(label, format(current), format(previous), format(delta));
    }

    private List<String> channelRow(Context ctx) {
        BigDecimal current = channelFee(ctx, ctx.period());
        BigDecimal previous = channelFee(ctx, previousMonth(ctx.period()));
        BigDecimal delta = current == null || previous == null ? null : current.subtract(previous);
        return List.of("渠道物流售后费", format(current), format(previous), format(delta));
    }

    private BigDecimal channelFee(Context ctx, String month) {
        if (month == null) return null;
        BigDecimal total = BigDecimal.ZERO;
        for (String field : List.of("平台费_元", "推广费_元", "普通运费_元", "加急运费_元", "售后费_元")) {
            BigDecimal part = ctx.reader().sum(SHEET_CONTRIBUTION, field, month);
            if (part == null) return null;
            total = total.add(part);
        }
        return wan(total);
    }

    private String previousMonth(String period) {
        return YearMonth.parse(period).minusMonths(1).toString();
    }

    private PackManifest.ReportFact fact(Context ctx, String code) {
        if (code == null || code.isEmpty()) return null;
        return ctx.facts().stream().filter(candidate -> candidate.code().equals(code))
                .findFirst().orElse(null);
    }

    private BigDecimal factValue(Context ctx, PackManifest.ReportFact fact) {
        return factValue(ctx, fact, ctx.period());
    }

    private BigDecimal factValue(Context ctx, PackManifest.ReportFact fact, String month) {
        return factAggregate(ctx, fact, month == null ? List.of() : List.of(month));
    }

    /** Aggregate declared facts over a month set without summing ratios or stock balances. */
    private BigDecimal factAggregate(Context ctx, PackManifest.ReportFact fact, List<String> months) {
        if (fact == null || months.isEmpty()) return null;
        if (fact.agg() == PackManifest.ReportFactAgg.SUM) {
            if (months.size() > 1) {
                BigDecimal total = null;
                for (String month : months) {
                    BigDecimal value = factAggregate(ctx, fact, List.of(month));
                    if (value != null) total = total == null ? value : total.add(value);
                }
                return total;
            }
            List<Group> groups = ctx.reader().groupSum(fact.objectType(), fact.groupField(),
                    fact.fieldA(), months.getFirst(), filter(fact));
            if (groups.isEmpty()) return null;
            return groups.stream().map(Group::value).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        if (months.size() > 1 && fact.agg() != PackManifest.ReportFactAgg.COMPLEMENT_RATIO) {
            BigDecimal numerator = null;
            BigDecimal denominator = null;
            for (String month : months) {
                FactParts parts = factParts(ctx, fact, month);
                if (parts == null) continue;
                numerator = numerator == null ? parts.numerator() : numerator.add(parts.numerator());
                denominator = denominator == null ? parts.denominator() : denominator.add(parts.denominator());
            }
            return ratioOf(numerator, denominator);
        }
        if (fact.agg() == PackManifest.ReportFactAgg.COMPLEMENT_RATIO && months.size() > 1) {
            BigDecimal total = BigDecimal.ZERO;
            int count = 0;
            for (String month : months) {
                BigDecimal value = factAggregate(ctx, fact, List.of(month));
                if (value == null) continue;
                total = total.add(value);
                count += 1;
            }
            return count == 0 ? null : total.divide(BigDecimal.valueOf(count), 6, RoundingMode.HALF_UP);
        }
        String month = months.getFirst();
        FactParts parts = factParts(ctx, fact, month);
        if (parts == null) return null;
        if (fact.agg() == PackManifest.ReportFactAgg.COMPLEMENT_RATIO) {
            return parts.numerator().signum() == 0 ? null
                    : parts.numerator().subtract(parts.denominator())
                            .divide(parts.numerator(), 6, RoundingMode.HALF_UP);
        }
        return ratioOf(parts.numerator(), parts.denominator());
    }

    private FactParts factParts(Context ctx, PackManifest.ReportFact fact, String month) {
        FactFilter filter = filter(fact);
        if (fact.agg() == PackManifest.ReportFactAgg.ROW_RATIO) {
            List<Map<String, String>> rows = ctx.reader().rows(fact.objectType(), month, filter);
            if (rows.isEmpty()) return null;
            BigDecimal numerator = BigDecimal.ZERO;
            for (Map<String, String> row : rows) {
                BigDecimal value = num(row.get(fact.fieldA()));
                if (value != null) numerator = numerator.add(value);
            }
            return new FactParts(numerator, BigDecimal.valueOf(rows.size()));
        }
        if (fact.agg() == PackManifest.ReportFactAgg.RATIO
                || fact.agg() == PackManifest.ReportFactAgg.COMPLEMENT_RATIO) {
            BigDecimal numerator = ctx.reader().sum(fact.objectType(), fact.fieldA(), month, filter);
            BigDecimal denominator = ctx.reader().sum(fact.objectType(), fact.fieldB(), month, filter);
            return numerator == null || denominator == null ? null : new FactParts(numerator, denominator);
        }
        List<Group> numeratorGroups = ctx.reader().groupAbsDiff(fact.objectType(), fact.groupField(),
                fact.fieldA(), fact.fieldB(), month, filter);
        if (numeratorGroups.isEmpty()) return null;
        BigDecimal numerator = numeratorGroups.stream().map(Group::value)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        String denominatorField = fact.agg() == PackManifest.ReportFactAgg.ABS_DIFF_RATIO
                ? fact.fieldB() : fact.fieldA();
        BigDecimal denominator = ctx.reader().sum(fact.objectType(), denominatorField, month, filter);
        return denominator == null ? null : new FactParts(numerator, denominator);
    }

    private BigDecimal ratioOf(BigDecimal numerator, BigDecimal denominator) {
        if (numerator == null || denominator == null || denominator.signum() == 0) return null;
        return numerator.divide(denominator, 6, RoundingMode.HALF_UP);
    }

    private List<Group> factGroups(Context ctx, PackManifest.ReportFact fact) {
        return factGroups(ctx, fact, ctx.period());
    }

    private List<Group> factGroups(Context ctx, PackManifest.ReportFact fact, String month) {
        if (fact == null) return List.of();
        FactFilter filter = filter(fact);
        if (fact.agg() == PackManifest.ReportFactAgg.SUM) {
            return ctx.reader().groupSum(fact.objectType(), fact.groupField(), fact.fieldA(), month, filter);
        }
        if (fact.agg() == PackManifest.ReportFactAgg.ROW_RATIO) {
            Map<String, BigDecimal> numerators = new LinkedHashMap<>();
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (Map<String, String> row : ctx.reader().rows(fact.objectType(), month, filter)) {
                String name = row.get(fact.groupField());
                BigDecimal value = num(row.get(fact.fieldA()));
                if (name == null || value == null) continue;
                numerators.merge(name, value, BigDecimal::add);
                counts.merge(name, 1, Integer::sum);
            }
            List<Group> ratios = new ArrayList<>();
            for (Map.Entry<String, BigDecimal> entry : numerators.entrySet()) {
                ratios.add(new Group(entry.getKey(), entry.getValue().divide(
                        BigDecimal.valueOf(counts.get(entry.getKey())), 6, RoundingMode.HALF_UP)));
            }
            return ratios;
        }
        List<Group> numerators = fact.agg() == PackManifest.ReportFactAgg.RATIO
                || fact.agg() == PackManifest.ReportFactAgg.COMPLEMENT_RATIO
                ? ctx.reader().groupSum(fact.objectType(), fact.groupField(), fact.fieldA(), month, filter)
                : ctx.reader().groupAbsDiff(fact.objectType(), fact.groupField(), fact.fieldA(),
                        fact.fieldB(), month, filter);
        String denominatorField = fact.agg() == PackManifest.ReportFactAgg.ABS_DIFF_RATIO_SELF
                ? fact.fieldA() : fact.fieldB();
        Map<String, BigDecimal> denominators = new LinkedHashMap<>();
        for (Group group : ctx.reader().groupSum(fact.objectType(), fact.groupField(), denominatorField,
                month, filter)) {
            denominators.put(group.name(), group.value());
        }
        List<Group> ratios = new ArrayList<>();
        for (Group numerator : numerators) {
            BigDecimal denominator = denominators.get(numerator.name());
            if (denominator == null || denominator.signum() == 0) continue;
            if (fact.agg() == PackManifest.ReportFactAgg.COMPLEMENT_RATIO
                    && numerator.value().signum() == 0) continue;
            BigDecimal value = fact.agg() == PackManifest.ReportFactAgg.COMPLEMENT_RATIO
                    ? numerator.value().subtract(denominator).divide(numerator.value(), 6, RoundingMode.HALF_UP)
                    : numerator.value().divide(denominator, 6, RoundingMode.HALF_UP);
            ratios.add(new Group(numerator.name(), value));
        }
        return ratios;
    }

    private FactFilter filter(PackManifest.ReportFact fact) {
        return FactFilter.of(fact.filterField(), fact.filterValue());
    }

    private List<ChapterFacts.Issue> ruleIssues(Context ctx) {
        return ruleIssues(ctx, ctx.period());
    }

    /** Rule hits for one month, grouped at the clue grain used by the monthly report. */
    private List<ChapterFacts.Issue> ruleIssues(Context ctx, String month) {
        List<ChapterFacts.Issue> issues = new ArrayList<>();
        for (PackManifest.ReportRule rule : ctx.rules()) {
            issues.addAll(scan(ctx, rule, month));
        }
        issues.sort((left, right) -> Integer.compare(issueOrder(left.ruleCode()),
                issueOrder(right.ruleCode())));
        return issues;
    }

    private List<ChapterFacts.Issue> scan(Context ctx, PackManifest.ReportRule rule, String month) {
        List<ChapterFacts.Issue> hits = new ArrayList<>();
        switch (rule.scan()) {
            case "OVERDUE_RECEIVABLE" -> {
                Map<String, BigDecimal> amounts = new LinkedHashMap<>();
                for (Map<String, String> row : ctx.reader().rows(SHEET_RECEIVABLE, month)) {
                    BigDecimal overdue = num(row.get("逾期余额_元"));
                    if (overdue != null && overdue.compareTo(rule.threshold()) > 0) {
                        amounts.merge(row.get("客户编码"), overdue, BigDecimal::add);
                    }
                }
                amounts.forEach((customer, amount) -> hits.add(issue(rule, customer, amount, null, amount)));
            }
            case "NEGATIVE_CONTRIBUTION" -> {
                for (Map<String, String> row : ctx.reader().rows(SHEET_CONTRIBUTION, month)) {
                    BigDecimal contribution = num(row.get("订单贡献_元"));
                    if (contribution != null && contribution.compareTo(rule.threshold()) < 0) {
                        hits.add(issue(rule, row.get("订单行编码"), contribution, null, contribution));
                    }
                }
            }
            case "LOW_FPY" -> {
                for (Group group : ctx.reader().groupSum(SHEET_INSPECTION, "产品编码",
                        "首次合格数量_台", month)) {
                    BigDecimal inspected = null;
                    for (Group den : ctx.reader().groupSum(SHEET_INSPECTION, "产品编码",
                            "投检数量_台", month)) {
                        if (den.name().equals(group.name())) inspected = den.value();
                    }
                    if (inspected == null || inspected.compareTo(BigDecimal.ZERO) == 0) continue;
                    BigDecimal fpy = group.value().divide(inspected, 4, RoundingMode.HALF_UP);
                    if (fpy.compareTo(rule.threshold()) < 0) {
                        hits.add(issue(rule, group.name(), fpy, rule.threshold(), null));
                    }
                }
            }
            case "SLOW_STOCK" -> {
                Map<String, BigDecimal> amounts = new LinkedHashMap<>();
                for (Map<String, String> row : ctx.reader().rows(SHEET_DISPOSAL, month)) {
                    BigDecimal amount = num(row.get("处置金额"));
                    if (amount != null && amount.compareTo(rule.threshold()) > 0) {
                        amounts.merge(text(row, "依据批次"), amount, BigDecimal::add);
                    }
                }
                amounts.forEach((lot, amount) -> hits.add(issue(rule, lot, amount, null, amount)));
            }
            case "LATE_DELIVERY", "LATE_WITH_SHORTAGE" -> {
                java.util.Set<String> shortages = new java.util.HashSet<>();
                if ("LATE_WITH_SHORTAGE".equals(rule.scan())) {
                    for (Map<String, String> shortage : ctx.reader().rows(SHEET_SHORTAGE, month)) {
                        String orderLine = text(shortage, "订单行编码");
                        if (!orderLine.isBlank()) shortages.add(orderLine);
                    }
                }
                for (Map<String, String> row : ctx.reader().rows(SHEET_DELIVERY, month)) {
                    Long days = lateDays(row.get("承诺签收日期"), row.get("实际签收日期"));
                    if (days == null || days <= rule.threshold().longValue()) continue;
                    String orderLine = text(row, "订单行编码");
                    boolean linked = shortages.contains(orderLine)
                            || text(row, "异常记录").contains("缺料");
                    if ("LATE_WITH_SHORTAGE".equals(rule.scan()) && !linked) continue;
                    hits.add(issue(rule, orderLine, BigDecimal.valueOf(days), null, null));
                }
            }
            case "PRICE_VARIANCE" -> {
                Map<String, BigDecimal> amounts = new LinkedHashMap<>();
                for (Map<String, String> row : ctx.reader().rows(SHEET_PRICE_VAR, month)) {
                    BigDecimal variance = num(row.get("价差额"));
                    if (variance != null && variance.compareTo(rule.threshold()) > 0) {
                        amounts.merge(text(row, "物料编码"), variance, BigDecimal::add);
                    }
                }
                amounts.forEach((material, amount) -> hits.add(issue(rule, material, amount, null, amount)));
            }
            case "ENERGY_PER_HOUR" -> {
                Map<String, BigDecimal> rises = new LinkedHashMap<>();
                Map<String, BigDecimal> baselines = new LinkedHashMap<>();
                for (Group group : ctx.reader().groupSum(SHEET_ENERGY, "产线编码", "用量_千瓦时",
                        month)) {
                    BigDecimal previous = null;
                    for (Group prior : ctx.reader().groupSum(SHEET_ENERGY, "产线编码", "用量_千瓦时",
                            previousMonth(month))) {
                        if (prior.name().equals(group.name())) previous = prior.value();
                    }
                    if (previous == null || previous.compareTo(BigDecimal.ZERO) <= 0) continue;
                    BigDecimal rise = group.value().subtract(previous)
                            .divide(previous, 4, RoundingMode.HALF_UP);
                    if (rise.compareTo(rule.threshold()) > 0) {
                        rises.put(group.name(), rise);
                        baselines.put(group.name(), previous);
                    }
                }
                String worst = rises.entrySet().stream()
                        .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
                if (worst != null) {
                    hits.add(issue(rule, worst, rises.get(worst), baselines.get(worst), null));
                }
            }
            default -> {
            }
        }
        return hits;
    }

    private ChapterFacts.Issue issue(PackManifest.ReportRule rule, String objectKey,
                                     BigDecimal observed, BigDecimal baseline, BigDecimal amount) {
        return new ChapterFacts.Issue(rule.code(), rule.name(), objectKey, observed, baseline, amount,
                rule.unit(), rule.owners(), rule.overlapGroup(), rule.explanation(), rule.suggestion());
    }

    private Long lateDays(String promised, String actual) {
        if (promised == null || actual == null || promised.isBlank() || actual.isBlank()) return null;
        try {
            return ChronoUnit.DAYS.between(LocalDate.parse(promised.substring(0, 10)),
                    LocalDate.parse(actual.substring(0, 10)));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private List<ChapterFacts.Forecast> forecasts(Context ctx) {
        List<ChapterFacts.Forecast> forecasts = new ArrayList<>();
        for (Map<String, String> row : ctx.reader().rows(SHEET_FORECAST, ctx.period())) {
            String report = String.valueOf(row.get("报告"));
            String deptCode = ctx.perspective().startsWith("dept_")
                    ? ctx.perspective().substring(5) : ctx.perspective();
            if (!report.equals(ctx.perspective()) && !report.equals(ctx.perspectiveName())
                    && !report.equals(deptCode)) continue;
            forecasts.add(new ChapterFacts.Forecast(row.get("指标"), row.get("名称"), row.get("单位"),
                    round2(num(row.get("实际"))), round2(num(row.get("预测"))),
                    round2(num(row.get("经验下界"))), round2(num(row.get("经验上界"))),
                    row.get("入选方法"), row.get("预测月"), row.get("状态")));
        }
        return forecasts;
    }

    private List<ChapterFacts.CashWeek> cashWeeks(Context ctx) {
        LocalDate start = YearMonth.parse(ctx.period()).atEndOfMonth();
        FrozenMetric cashMetric = ctx.metrics().get("CASH");
        if (cashMetric == null || cashMetric.value() == null
                || !STATUS_COMPUTED.equals(cashMetric.status())) {
            return List.of();
        }
        BigDecimal opening = wan(cashMetric.value());
        List<Map<String, String>> receivables = ctx.reader().rows(SHEET_RECEIVABLE, ctx.period());
        List<Map<String, String>> payables = ctx.reader().rows(SHEET_PAYABLE, ctx.period());
        if (receivables.isEmpty() || payables.isEmpty()) return List.of();
        List<BigDecimal> inflows = new ArrayList<>();
        List<BigDecimal> outflows = new ArrayList<>();
        for (int week = 0; week < CASH_WEEKS; week++) {
            inflows.add(dueAmount(receivables, start, week));
            outflows.add(dueAmount(payables, start, week));
        }
        List<ChapterFacts.CashWeek> weeks = new ArrayList<>();
        BigDecimal balance = opening;
        for (int week = 0; week < CASH_WEEKS; week++) {
            balance = balance.add(inflows.get(week)).subtract(outflows.get(week));
            weeks.add(new ChapterFacts.CashWeek(week + 1, inflows.get(week), outflows.get(week), balance));
        }
        return weeks;
    }

    private BigDecimal dueAmount(List<Map<String, String>> rows, LocalDate start, int week) {
        BigDecimal total = BigDecimal.ZERO;
        for (Map<String, String> row : rows) {
            String due = row.get("到期日期");
            BigDecimal balance = num(row.get("期末余额_元"));
            if (due == null || due.isBlank() || balance == null) continue;
            LocalDate dueDate;
            try {
                dueDate = LocalDate.parse(due.substring(0, 10));
            } catch (RuntimeException e) {
                continue;
            }
            long days = ChronoUnit.DAYS.between(start, dueDate);
            if (days / 7 == week) total = total.add(wan(balance));
        }
        return total;
    }

    private ChapterFacts.Table rowTable(Context ctx, String sheet, String title, List<String> columns) {
        List<List<String>> rows = new ArrayList<>();
        for (Map<String, String> row : ctx.reader().rows(sheet, SHEET_MEASURE.equals(sheet) ? null : ctx.period())) {
            List<String> cells = new ArrayList<>();
            for (String column : columns) {
                cells.add(text(row, column));
            }
            rows.add(cells);
        }
        return new ChapterFacts.Table(title, columns, rows, rows.isEmpty() ? "本期无登记记录" : "");
    }

    /** Department measure chapters only include registrations owned by that department. */
    private ChapterFacts.Table departmentMeasureTable(Context ctx, List<String> columns) {
        String dept = departmentCode(ctx);
        List<List<String>> rows = new ArrayList<>();
        for (Map<String, String> row : ctx.reader().rows(SHEET_MEASURE, null)) {
            if (!dept.isEmpty() && !"D00".equals(dept)
                    && !dept.equals(row.get("主责部门编码"))) continue;
            List<String> cells = new ArrayList<>();
            for (String column : columns) cells.add(text(row, column));
            rows.add(cells);
        }
        return new ChapterFacts.Table("本月措施与承诺", columns, rows,
                rows.isEmpty() ? "本部门暂无登记措施" : "");
    }

    private List<ChapterFacts.Issue> departmentIssues(Context ctx, List<ChapterFacts.Issue> issues) {
        String dept = departmentCode(ctx);
        if (dept.isEmpty() || "D00".equals(dept)) return issues;
        return issues.stream()
                .filter(issue -> issue.owners().stream().anyMatch(dept::equals))
                .toList();
    }

    private String departmentCode(Context ctx) {
        return ctx.perspective().startsWith("dept_")
                ? ctx.perspective().substring("dept_".length()) : "";
    }

    private List<String> sources(Context ctx, String sheet) {
        List<String> sources = new ArrayList<>();
        sources.add("月度数据版本 " + ctx.period());
        if (sheet != null) sources.add(sheet);
        return sources;
    }

    private String template(String pattern, Context ctx, ChapterFacts facts,
                            List<ChapterFacts.Issue> issues, String mainCode, Map<String, String> params) {
        ChapterFacts.Kpi main = facts.kpis().stream()
                .filter(kpi -> kpi.code().equals(mainCode)).findFirst()
                .orElse(facts.kpis().isEmpty() ? null : facts.kpis().getFirst());
        ChapterFacts.Forecast forecast = facts.forecasts().isEmpty() ? null : facts.forecasts().getFirst();
        Map<String, String> values = new LinkedHashMap<>();
        values.put("mainLabel", main == null ? "" : main.label());
        values.put("mainValue", main == null ? "" : format(main.value()));
        values.put("mainUnit", main == null ? "" : main.unit());
        values.put("deltaDir", main == null || main.delta() == null ? DIR_FLAT : dir(main.delta()));
        boolean flat = main == null || main.delta() == null || main.delta().signum() == 0;
        values.put("deltaAbs", flat ? "" : format(main.delta().abs()));
        values.put("deltaUnit", flat ? "" : main.deltaUnit());
        values.put("issueCount", String.valueOf(issues.size()));
        values.put("itemCount", String.valueOf(facts.kpis().stream()
                .filter(kpi -> "items".equals(kpi.code())).findFirst()
                .map(kpi -> format(kpi.value())).orElse("0")));
        values.put("reviewCount", String.valueOf(facts.kpis().stream()
                .filter(kpi -> "reviews".equals(kpi.code())).findFirst()
                .map(kpi -> format(kpi.value())).orElse("0")));
        values.put("forecastLabel", forecast == null ? "" : forecast.label());
        values.put("forecastValue", forecast == null ? ""
                : format(forecastDisplayValue(forecast.forecast(), forecast.unit())));
        values.put("forecastUnit", forecast == null ? "" : forecastDisplayUnit(forecast.unit()));
        values.put("object", params.getOrDefault("object", ""));
        ChapterFacts.Kpi revenue = kpi(facts, "REV");
        ChapterFacts.Kpi margin = kpi(facts, "OP_RATE");
        values.put("revenueValue", revenue == null ? "" : format(revenue.value()));
        values.put("revenueUnit", revenue == null ? "" : revenue.unit());
        values.put("rateValue", margin == null ? "" : format(margin.value()));
        values.put("rateUnit", margin == null ? "" : margin.unit());
        String result = pattern;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            result = result.replace("{" + entry.getKey() + "}",
                    entry.getValue() == null ? "" : entry.getValue());
        }
        return result.replaceAll("\\s+", " ").trim();
    }

    private ChapterFacts.Kpi kpi(ChapterFacts facts, String code) {
        return facts.kpis().stream().filter(item -> item.code().equals(code)).findFirst().orElse(null);
    }

    private String analysis(Context ctx, String componentKey, ChapterFacts facts,
                            List<ChapterFacts.Issue> issues, Map<String, String> params) {
        if ("dept-4".equals(componentKey)) {
            if ("dept_D00".equals(ctx.perspective())) {
                if (issues.isEmpty()) return "本期规则未命中，无需协同核实。";
                ChapterFacts.Issue first = issues.getFirst();
                return "优先核查 " + first.objectKey() + " 的" + first.name() + "。线索尚待业务确认。";
            }
            return issues.isEmpty() ? "本期规则未命中，无需协同核实。"
                    : issues.stream().map(ChapterFacts.Issue::explanation).distinct()
                            .reduce((a, b) -> a + "；" + b).orElse("");
        }
        if ("dept-5".equals(componentKey) && "dept_D00".equals(ctx.perspective())) {
            return facts.cashWeeks().isEmpty()
                    ? "预测按截止月可用数据计算，历史样本有限。"
                    : "仅按已登记的存量到期收付款测算，未包括未来新增交易。";
        }
        if ("dept-6".equals(componentKey) && "dept_D00".equals(ctx.perspective())) {
            ChapterFacts.Kpi items = kpi(facts, "items");
            ChapterFacts.Kpi completed = kpi(facts, "completed");
            ChapterFacts.Kpi reviews = kpi(facts, "reviews");
            if (items == null || items.value() == null || items.value().signum() == 0) {
                return "无上期登记事项，暂不能评价改善成效。";
            }
            return "已登记完成 " + format(completed.value()) + " 项，已登记效果复核 "
                    + format(reviews.value()) + " 项。";
        }
        if ("dept-2".equals(componentKey) && isEnterpriseProfit(ctx, params.getOrDefault("fact", ""))) {
            return "毛利 " + format(metricWan(ctx, "GM")) + " " + UNIT_WAN
                    + "，扣除渠道物流售后、管理和研发费用后形成经营利润。";
        }
        if (isEnterpriseTargets(ctx, componentKey)) {
            ChapterFacts.Kpi targets = kpi(facts, "targets");
            boolean hasTargets = targets != null && targets.value() != null
                    && targets.value().signum() > 0;
            return hasTargets ? "按指标方向和正式版本核对目标差异。"
                    : "当前无正式目标。月度变化仅供复盘，暂不评定达成率。";
        }
        if ("dept-1".equals(componentKey) || "dept-2".equals(componentKey)) {
            List<String> sentences = new ArrayList<>();
            for (ChapterFacts.Kpi kpi : facts.kpis()) {
                if (kpi.delta() == null || kpi.delta().compareTo(BigDecimal.ZERO) == 0) continue;
                sentences.add(kpi.label() + "环比" + dir(kpi.delta()) + " "
                        + format(kpi.delta().abs()) + " " + kpi.deltaUnit() + "。");
            }
            if (!sentences.isEmpty()) return String.join("", sentences);
        }
        return params.getOrDefault("aim", "");
    }

    private String recommendation(Context ctx, String componentKey, ChapterFacts facts,
                                  List<ChapterFacts.Issue> issues, Map<String, String> params) {
        if ("dept-4".equals(componentKey) && !issues.isEmpty()) {
            if ("dept_D00".equals(ctx.perspective())) return issues.getFirst().suggestion();
            return issues.stream().map(ChapterFacts.Issue::suggestion).distinct()
                    .reduce((a, b) -> a + "；" + b).orElse("");
        }
        if ("dept-6".equals(componentKey) && "dept_D00".equals(ctx.perspective())) {
            return "对照责任人、截止日和验收依据，记录措施实施前后的同口径指标。";
        }
        if (isEnterpriseTargets(ctx, componentKey)) {
            return "确认目标值、方向、适用期间和权重，再提交复核。" + params.getOrDefault("aim", "");
        }
        return params.getOrDefault("aim", "");
    }

    private String dir(BigDecimal delta) {
        int sign = delta.compareTo(BigDecimal.ZERO);
        return sign > 0 ? DIR_UP : sign < 0 ? DIR_DOWN : DIR_FLAT;
    }

    private BigDecimal wan(BigDecimal value) {
        return value == null ? null : value.divide(WAN, MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private String format(BigDecimal value) {
        return value == null ? "—" : value.stripTrailingZeros().toPlainString();
    }

    private String text(Map<String, String> row, String key) {
        String value = row.get(key);
        return value == null ? "" : value;
    }

    private BigDecimal round2(BigDecimal value) {
        return value == null ? null : value.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private BigDecimal num(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
