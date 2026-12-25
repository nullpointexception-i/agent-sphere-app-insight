package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.pack.PackManifest;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Assembles the manufacturing (D06) specialty chapters: five chapters stacking nineteen pages.
 * Values are recomputed from frozen ledger and simulated-supplement facts; the manufacturing
 * domain is an internal settlement view and never merges into enterprise revenue (ADR 0003).
 */
class ManufacturingChapterAssembler {

    private static final BigDecimal WAN = new BigDecimal("10000");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final String STATUS_COMPUTED = "COMPUTED";
    private static final String STATUS_MISSING = "MISSING_INPUT";
    private static final String MISSING_REASON = "待取数";
    private static final String UNIT_WAN = "万元";
    private static final String UNIT_PERCENT = "%";
    private static final String UNIT_YUAN = "元";
    private static final String UNIT_PER_UNIT = "元/台";
    private static final String UNIT_UNIT = "台";
    private static final String UNIT_DAY = "天";
    private static final String UNIT_PP = "个百分点";
    private static final String UNIT_HOUR = "小时";
    private static final String UNIT_MINUTE = "分钟";
    private static final String UNIT_ITEM = "项";
    private static final String SHEET_WORK_ORDER = "生产工单与成本";
    private static final String SHEET_SCHEDULE = "生产排产计划";
    private static final String SHEET_INVENTORY_FLOW = "成品库存流水";
    private static final String SHEET_EQUIPMENT = "设备运行日志";
    private static final String SHEET_DELIVERY = "交付完成台账";
    private static final String SHEET_TRIAL = "试产生命周期";
    private static final String SHEET_SETTLEMENT = "制造管理结算";
    private static final String SHEET_COST_DRIVER = "单台成本因素";
    private static final String SHEET_MATERIAL_DRIVER = "签收材料因素";
    private static final String SHEET_SAVING_METHOD = "材料降本方式";
    private static final String SHEET_SAVING_PROJECT = "降本项目台账";
    private static final String SHEET_BENEFIT_MONTHLY = "项目效益月账";
    private static final String SHEET_QUALITY_EXPENSE = "质量费用明细";
    private static final String SHEET_INCOMING = "来料检验";
    private static final String SHEET_INSPECTION = "制程与成品检验";
    private static final String SHEET_OEE_TARGET = "OEE模拟目标对照";
    private static final String SHEET_SIX_LOSSES = "六大损失";
    private static final String SHEET_ABNORMAL_HOURS = "异常工时补充";
    private static final String SHEET_ABNORMAL_ORDERS = "工单异常分类";
    private static final String SHEET_INVENTORY_BATCH = "完整库存批次";
    private static final String SHEET_ENERGY = "能源消耗";
    private static final String SHEET_ENERGY_BUDGET = "能源归集与预算";
    private static final String SHEET_MEASURE = "改善行动跟踪";
    private static final String SHEET_FORECAST = "预测模型复算";
    private static final String SHEET_ACTUAL_BASIS = "预测实绩依据";
    private static final String D06_DEPT = "D06";
    private static final List<String> D06_OWNERS = List.of("D06", "D04", "D02", "D07", "D08");
    private static final List<String> FORECAST_MODELS = List.of("OUTPUT", "UNIT_COST", "OTIF", "OEE",
            "FPY", "OH_RATE");

    private final ReportChapterComposer composer;

    ManufacturingChapterAssembler(ReportChapterComposer composer) {
        this.composer = composer;
    }

    boolean supports(String componentKey) {
        return switch (componentKey) {
            case "mfg-overview", "mfg-production", "mfg-margin", "mfg-quality", "mfg-actions" -> true;
            default -> false;
        };
    }

    ReportChapterComposer.Composed compose(ReportChapterComposer.Context ctx,
                                           PackManifest.ReportChapter chapter,
                                           List<ChapterFacts.Issue> issues) {
        List<ChapterFacts.Issue> owned = issuesFor(issues, D06_OWNERS);
        ChapterFacts facts = switch (chapter.componentKey()) {
            case "mfg-overview" -> overview(ctx, owned);
            case "mfg-production" -> production(ctx, owned);
            case "mfg-margin" -> cost(ctx, owned);
            case "mfg-quality" -> quality(ctx, owned);
            case "mfg-actions" -> actions(ctx, owned);
            default -> throw new IllegalArgumentException(
                    "unknown manufacturing component: " + chapter.componentKey());
        };
        String headline = facts.pages().isEmpty() ? "" : facts.pages().getFirst().conclusion();
        String analysis = owned.isEmpty() ? chapter.params().getOrDefault("aim", "")
                : owned.stream().map(ChapterFacts.Issue::explanation).distinct()
                        .reduce((a, b) -> a + "；" + b).orElse("");
        String recommendation = owned.isEmpty() ? chapter.params().getOrDefault("aim", "")
                : owned.stream().map(ChapterFacts.Issue::suggestion).distinct()
                        .reduce((a, b) -> a + "；" + b).orElse("");
        return new ReportChapterComposer.Composed(headline, analysis, recommendation, facts);
    }

    // ===== chapter 01: overview =====

    private ChapterFacts overview(ReportChapterComposer.Context ctx, List<ChapterFacts.Issue> issues) {
        Map<String, BigDecimal> wide = wideRow(ctx, ctx.period());
        Map<String, BigDecimal> prior = wideRow(ctx, previousMonth(ctx.period()));
        List<Map<String, String>> delivery = ctx.reader().rows(SHEET_DELIVERY, ctx.period());
        long due = delivery.stream().filter(row -> num(row.get("本期计划")) != null
                && num(row.get("本期计划")).compareTo(BigDecimal.ZERO) > 0).count();
        long onTime = delivery.stream().filter(row -> "COMPLETE_ONTIME".equals(row.get("状态"))).count();
        BigDecimal output = wide.get("产量");
        BigDecimal unitCost = ratio(sumField(ctx.reader().rows(SHEET_WORK_ORDER, ctx.period()),
                "实际总成本_元"), output);
        List<Map<String, String>> inspection = ctx.reader().rows(SHEET_INSPECTION, ctx.period());
        BigDecimal fpy = percent(ratio(sumField(inspection, "首次合格数量_台"),
                sumField(inspection, "投检数量_台")));
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(kpi("OUTPUT", "完工产量", output, UNIT_UNIT, delta(output, prior.get("产量")),
                UNIT_UNIT, "工单最终合格量；入库量另列"));
        kpis.add(kpi("OTIF", "按时交付率", percent(ratio(BigDecimal.valueOf(onTime),
                BigDecimal.valueOf(due))), UNIT_PERCENT, null, UNIT_PP, "本月到期订单行按时足量率"));
        kpis.add(kpi("UNIT_COST", "单台成本", round2(unitCost), UNIT_PER_UNIT,
                delta(round2(unitCost), round2(prior.get("单台成本"))), UNIT_PER_UNIT,
                "工单制造成本 / 合格完工量"));
        kpis.add(kpi("FPY", "一次良率", fpy, UNIT_PERCENT, null, UNIT_PP, "首次合格量 ÷ 投检量"));
        kpis.add(kpi("OEE", "OEE", round4(wide.get("OEE")), UNIT_PERCENT,
                delta(round4(wide.get("OEE")), round4(prior.get("OEE"))), UNIT_PP,
                "理论合格产量时间 ÷ 计划生产时间，工时不预先取整"));
        kpis.add(kpi("MFG_GM", "制造域毛利", wide.get("制造域毛利"), UNIT_YUAN,
                delta(wide.get("制造域毛利"), prior.get("制造域毛利")), UNIT_YUAN,
                "模拟补充；内部管理结算收入−工单制造成本，非外部收入"));
        List<ChapterFacts.Series> series = new ArrayList<>();
        series.add(monthSeries(ctx, "制造域管理毛利趋势", UNIT_WAN,
                month -> wan(wideRow(ctx, month).get("制造域毛利")), "computed:monthly-basis"));
        series.add(productCostChart(ctx));
        series.add(lineOutputContribution(ctx));
        List<ChapterFacts.Table> tables = new ArrayList<>();
        tables.add(coreTargetTable(kpis));
        tables.add(simBasisTable(ctx, wide, prior));
        tables.add(boundaryTable());
        String conclusion = "结论制造中心：完工产量 " + format(output) + " 台；按时交付率 "
                + format(percent(ratio(BigDecimal.valueOf(onTime), BigDecimal.valueOf(due))))
                + " %；单台成本 " + format(round2(unitCost)) + " 元/台；OEE "
                + format(round4(wide.get("OEE"))) + " %。制造域毛利为内部结算口径，不并入企业外部收入。";
        ChapterFacts page = new ChapterFacts(kpis, List.of(), series, tables, issues, List.of(),
                List.of(), sources(ctx, "computed:monthly-basis"));
        return chapter(List.of(new ChapterFacts.PageBlock("overview", "核心指标达成总览", conclusion,
                page)), issues, sources(ctx, "computed:monthly-basis"));
    }

    private ChapterFacts.Series productCostChart(ReportChapterComposer.Context ctx) {
        Map<String, BigDecimal> costByProduct = new LinkedHashMap<>();
        for (Map<String, String> row : ctx.reader().rows(SHEET_SETTLEMENT, ctx.period())) {
            costByProduct.merge(row.get("产品编码"),
                    num(row.get("制造成本")) == null ? BigDecimal.ZERO : num(row.get("制造成本")),
                    BigDecimal::add);
        }
        List<String> labels = new ArrayList<>(costByProduct.keySet());
        List<BigDecimal> values = new ArrayList<>();
        for (String label : labels) values.add(costByProduct.get(label));
        return new ChapterFacts.Series("产品制造成本", UNIT_YUAN, labels,
                List.of(new ChapterFacts.NamedSeries("制造成本", values)), SHEET_SETTLEMENT);
    }

    private ChapterFacts.Series lineOutputContribution(ReportChapterComposer.Context ctx) {
        Map<String, BigDecimal> current = groupValues(ctx, SHEET_WORK_ORDER, "产线编码",
                "最终合格产量_台", ctx.period());
        Map<String, BigDecimal> previous = groupValues(ctx, SHEET_WORK_ORDER, "产线编码",
                "最终合格产量_台", previousMonth(ctx.period()));
        Map<String, BigDecimal> deltas = new LinkedHashMap<>();
        for (String key : current.keySet()) {
            deltas.put(key, delta(current.get(key), previous.getOrDefault(key, BigDecimal.ZERO)));
        }
        List<Map.Entry<String, BigDecimal>> sorted = new ArrayList<>(deltas.entrySet());
        sorted.sort((a, b) -> compareDesc(abs(a.getValue()), abs(b.getValue())));
        List<String> labels = new ArrayList<>();
        List<BigDecimal> values = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> entry : sorted) {
            labels.add(entry.getKey());
            values.add(entry.getValue());
        }
        return new ChapterFacts.Series("主要对象对指标环比变化的贡献", UNIT_UNIT, labels,
                List.of(new ChapterFacts.NamedSeries("变化贡献", values)), SHEET_WORK_ORDER);
    }

    private ChapterFacts.Table simBasisTable(ReportChapterComposer.Context ctx,
                                             Map<String, BigDecimal> wide,
                                             Map<String, BigDecimal> prior) {
        List<List<String>> rows = List.of(
                List.of("产量", format(wide.get("产量")), format(prior.get("产量")), "", "工单最终合格量"),
                List.of("单台成本", format(wide.get("单台成本")), format(prior.get("单台成本")), "",
                        "制造成本÷合格产量"),
                List.of("制造域毛利", format(wide.get("制造域毛利")), format(prior.get("制造域毛利")),
                        "", "模拟补充；内部结算口径"),
                List.of("OEE", format(wide.get("OEE")), format(prior.get("OEE")), "",
                        "全精度工时相除"));
        return new ChapterFacts.Table("核心指标与模拟核算依据",
                List.of("指标", "本月", "上月", "同期", "口径"), rows, "同期模拟基准待取数");
    }

    private ChapterFacts.Table boundaryTable() {
        List<List<String>> rows = List.of(
                List.of("完工与入库按产线核对", "核实排产计划版本与入库流水"),
                List.of("交付按到期订单行口径", "核实延期原因与缺料记录"),
                List.of("成本按材料人工制费分解", "核实模拟因素与领料超耗"),
                List.of("OEE 按全精度工时汇总", "核实六大损失与设备日志"));
        return new ChapterFacts.Table("经营判断与责任边界", List.of("内容", "本部门需核实"), rows, "");
    }

    // ===== chapter 02: production / delivery / trial =====

    private ChapterFacts production(ReportChapterComposer.Context ctx, List<ChapterFacts.Issue> issues) {
        List<Map<String, String>> schedule = ctx.reader().rows(SHEET_SCHEDULE, ctx.period());
        List<Map<String, String>> flow = ctx.reader().rows(SHEET_INVENTORY_FLOW, ctx.period());
        BigDecimal planned = sumField(schedule, "计划数量_台");
        BigDecimal inbound = BigDecimal.ZERO;
        for (Map<String, String> row : flow) {
            if ("完工入库".equals(row.get("收发类型"))) {
                BigDecimal qty = num(row.get("带符号数量_台"));
                if (qty != null) inbound = inbound.add(qty);
            }
        }
        Map<String, BigDecimal> planByLine = groupValues(ctx, SHEET_SCHEDULE, "产线编码",
                "计划数量_台", ctx.period());
        Map<String, BigDecimal> inboundByLine = new LinkedHashMap<>();
        for (Map<String, String> row : flow) {
            if (!"完工入库".equals(row.get("收发类型"))) continue;
            String line = lineOfOrder(ctx, row.get("关联业务单号"));
            BigDecimal qty = num(row.get("带符号数量_台"));
            if (line != null && qty != null) inboundByLine.merge(line, qty, BigDecimal::add);
        }
        BigDecimal gap = BigDecimal.ZERO;
        for (Map.Entry<String, BigDecimal> entry : planByLine.entrySet()) {
            BigDecimal actual = inboundByLine.getOrDefault(entry.getKey(), BigDecimal.ZERO);
            if (entry.getValue().compareTo(actual) > 0) {
                gap = gap.add(entry.getValue().subtract(actual));
            }
        }
        List<Map<String, String>> equipment = ctx.reader().rows(SHEET_EQUIPMENT, ctx.period());
        BigDecimal changeoverMinutes = sumField(equipment, "换模总分钟");
        BigDecimal changeoverCount = sumField(equipment, "换模次数");
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(kpi("INBOUND_RATE", "完工入库达成率", percent(ratio(inbound, planned)), UNIT_PERCENT,
                null, UNIT_PP, "当月入库流水量 ÷ 排产计划量"));
        kpis.add(kpi("OUTPUT", "完工产量", wideRow(ctx, ctx.period()).get("产量"), UNIT_UNIT, null,
                UNIT_UNIT, "按入库日期"));
        kpis.add(kpi("GAP", "缺口产量", gap, UNIT_UNIT, null, UNIT_UNIT,
                "各产线不足计划的正缺口合计，不与超额互抵"));
        kpis.add(kpi("CHANGEOVER", "换模时间", round2(ratio(changeoverMinutes, changeoverCount)),
                "分钟/次", null, "分钟/次", "模拟补充；日志换模总分钟/换模次数"));
        List<String> lines = new ArrayList<>(planByLine.keySet());
        List<BigDecimal> planValues = new ArrayList<>();
        List<BigDecimal> inboundValues = new ArrayList<>();
        List<BigDecimal> rateValues = new ArrayList<>();
        List<BigDecimal> changeoverValues = new ArrayList<>();
        Map<String, BigDecimal> changeoverByLine = groupValues(ctx, SHEET_EQUIPMENT, "产线编码",
                "换模总分钟", ctx.period());
        for (String line : lines) {
            planValues.add(planByLine.get(line));
            inboundValues.add(inboundByLine.getOrDefault(line, BigDecimal.ZERO));
            rateValues.add(percent(ratio(inboundByLine.getOrDefault(line, BigDecimal.ZERO),
                    planByLine.get(line))));
            changeoverValues.add(changeoverByLine.getOrDefault(line, BigDecimal.ZERO));
        }
        List<ChapterFacts.Series> series = List.of(
                new ChapterFacts.Series("各产线计划与实际入库", UNIT_UNIT, lines,
                        List.of(new ChapterFacts.NamedSeries("排产计划", planValues),
                                new ChapterFacts.NamedSeries("实际入库", inboundValues)), SHEET_SCHEDULE),
                new ChapterFacts.Series("各产线入库达成率", UNIT_PERCENT, lines,
                        List.of(new ChapterFacts.NamedSeries("达成率", rateValues)), SHEET_SCHEDULE),
                new ChapterFacts.Series("产线换模总时间", UNIT_MINUTE, lines,
                        List.of(new ChapterFacts.NamedSeries("换模总分钟", changeoverValues)),
                        SHEET_EQUIPMENT));
        String conclusion = "结论完工入库达成率 " + format(percent(ratio(inbound, planned)))
                + " %；缺口产量 " + format(gap) + " 台。按产线合计后再相除，换模时间按设备日志汇总。";
        ChapterFacts page = new ChapterFacts(kpis, List.of(), series, List.of(), issues, List.of(),
                List.of(), sources(ctx, SHEET_INVENTORY_FLOW));

        List<Map<String, String>> delivery = ctx.reader().rows(SHEET_DELIVERY, ctx.period());
        long due = delivery.stream().filter(row -> num(row.get("本期计划")) != null
                && num(row.get("本期计划")).compareTo(BigDecimal.ZERO) > 0).count();
        long onTime = delivery.stream().filter(row -> "COMPLETE_ONTIME".equals(row.get("状态"))).count();
        List<Map<String, String>> late = delivery.stream()
                .filter(row -> num(row.get("延期天数")) != null
                        && num(row.get("延期天数")).compareTo(BigDecimal.ZERO) > 0).toList();
        BigDecimal avgDelay = BigDecimal.ZERO;
        for (Map<String, String> row : late) avgDelay = avgDelay.add(num(row.get("延期天数")));
        avgDelay = late.isEmpty() ? BigDecimal.ZERO
                : avgDelay.divide(BigDecimal.valueOf(late.size()), 2, RoundingMode.HALF_UP);
        Map<String, BigDecimal> lateByCustomer = new LinkedHashMap<>();
        for (Map<String, String> row : late) {
            lateByCustomer.merge(row.get("客户编码"),
                    num(row.get("订单数量")) == null ? BigDecimal.ZERO : num(row.get("订单数量")),
                    BigDecimal::add);
        }
        List<Map.Entry<String, BigDecimal>> topCustomers = new ArrayList<>(lateByCustomer.entrySet());
        topCustomers.sort((a, b) -> compareDesc(a.getValue(), b.getValue()));
        BigDecimal top3 = BigDecimal.ZERO;
        BigDecimal lateTotal = BigDecimal.ZERO;
        for (int i = 0; i < topCustomers.size(); i++) {
            lateTotal = lateTotal.add(topCustomers.get(i).getValue());
            if (i < 3) top3 = top3.add(topCustomers.get(i).getValue());
        }
        List<ChapterFacts.Kpi> deliveryKpis = new ArrayList<>();
        deliveryKpis.add(kpi("OTIF", "按时交付率", percent(ratio(BigDecimal.valueOf(onTime),
                BigDecimal.valueOf(due))), UNIT_PERCENT, null, UNIT_PP, "到期订单行口径"));
        deliveryKpis.add(kpi("LATE_ORDERS", "延期订单", BigDecimal.valueOf(late.size()), "行", null,
                "行", "含到期未足量；与已签收准时率区分"));
        deliveryKpis.add(kpi("AVG_DELAY", "平均延期", avgDelay, UNIT_DAY, null, UNIT_DAY,
                "模拟补充；本期完整到期订单集合，无延期时为0"));
        deliveryKpis.add(kpi("TOP3_LATE", "TOP3 延期客户集中度",
                percent(ratio(top3, lateTotal)), UNIT_PERCENT, null, UNIT_PP,
                "模拟补充；无延期客户时无集中风险，展示0"));
        List<String> lateLabels = new ArrayList<>();
        List<BigDecimal> lateValues = new ArrayList<>();
        List<List<String>> lateRows = new ArrayList<>();
        for (Map<String, String> row : late) {
            lateLabels.add(row.get("订单行编码"));
            lateValues.add(num(row.get("延期天数")));
            lateRows.add(List.of(text(row, "订单行编码"), text(row, "产品编码"), text(row, "客户编码"),
                    text(row, "订单数量"), text(row, "上期已交付"), text(row, "本期计划"),
                    text(row, "本期交付"), text(row, "完成率"), text(row, "延期天数"), text(row, "原因")));
        }
        Map<String, BigDecimal> qtyByStatus = new LinkedHashMap<>();
        for (Map<String, String> row : delivery) {
            qtyByStatus.merge(row.get("状态"),
                    num(row.get("订单数量")) == null ? BigDecimal.ZERO : num(row.get("订单数量")),
                    BigDecimal::add);
        }
        List<ChapterFacts.Series> deliverySeries = List.of(
                new ChapterFacts.Series("订单延期天数", UNIT_DAY, lateLabels,
                        List.of(new ChapterFacts.NamedSeries("延期天数", lateValues)), SHEET_DELIVERY),
                new ChapterFacts.Series("交付状态对应订单数量", UNIT_UNIT,
                        new ArrayList<>(qtyByStatus.keySet()),
                        List.of(new ChapterFacts.NamedSeries("订单数量",
                                new ArrayList<>(qtyByStatus.values()))), SHEET_DELIVERY));
        ChapterFacts.Table lateTable = new ChapterFacts.Table("TOP10 延期订单",
                List.of("订单行", "产品", "客户", "订单数量", "上期已交付", "本期计划", "本期实际交付",
                        "完成率", "延期天数", "原因核实"), lateRows, lateRows.isEmpty() ? "本期无延期订单" : "");
        String deliveryConclusion = "结论按时交付率 " + format(percent(ratio(BigDecimal.valueOf(onTime),
                BigDecimal.valueOf(due)))) + " %；延期订单 " + late.size() + " 行；平均延期 "
                + format(avgDelay) + " 天。延期天数取实际签收日与承诺日的正差，未完成截至月末。";
        ChapterFacts deliveryPage = new ChapterFacts(deliveryKpis, List.of(), deliverySeries,
                List.of(lateTable), issues, List.of(), List.of(), sources(ctx, SHEET_DELIVERY));

        List<Map<String, String>> trial = ctx.reader().rows(SHEET_TRIAL, ctx.period());
        String monthEnd = YearMonth.parse(ctx.period()).atEndOfMonth().toString();
        long inTrial = trial.stream().filter(row -> !released(row, monthEnd)).count();
        long releasedCount = trial.stream().filter(row -> released(row, monthEnd)).count();
        BigDecimal cycleSum = BigDecimal.ZERO;
        long cycleCount = 0;
        BigDecimal firstChecked = BigDecimal.ZERO;
        BigDecimal firstPassed = BigDecimal.ZERO;
        List<String> trialLabels = new ArrayList<>();
        List<BigDecimal> planCycles = new ArrayList<>();
        List<BigDecimal> actualCycles = new ArrayList<>();
        List<List<String>> trialRows = new ArrayList<>();
        for (Map<String, String> row : trial) {
            trialLabels.add(row.get("试产批次"));
            planCycles.add(num(row.get("计划周期")));
            actualCycles.add(num(row.get("实际周期")));
            if (released(row, monthEnd)) {
                BigDecimal cycle = num(row.get("实际周期"));
                if (cycle != null) {
                    cycleSum = cycleSum.add(cycle);
                    cycleCount++;
                }
                BigDecimal checked = num(row.get("首月投检"));
                BigDecimal passed = num(row.get("首月合格"));
                if (checked != null) firstChecked = firstChecked.add(checked);
                if (passed != null) firstPassed = firstPassed.add(passed);
            }
            BigDecimal planCycle = num(row.get("计划周期"));
            BigDecimal actualCycle = num(row.get("实际周期"));
            trialRows.add(List.of(text(row, "产品编码") + " / " + text(row, "试产批次"),
                    text(row, "状态"), text(row, "计划周期"), text(row, "实际周期"),
                    format(delta(actualCycle, planCycle)),
                    format(percent(ratio(num(row.get("首月合格")), num(row.get("首月投检"))))),
                    text(row, "量产验证口径"), text(row, "改进措施")));
        }
        List<ChapterFacts.Kpi> trialKpis = new ArrayList<>();
        trialKpis.add(kpi("IN_TRIAL", "在试产品", BigDecimal.valueOf(inTrial), "款", null, "款",
                "模拟补充；生命周期台账未放行项目"));
        trialKpis.add(kpi("RELEASED", "转量产", BigDecimal.valueOf(releasedCount), "款", null, "款",
                "模拟补充；实际放行日期不晚于月末"));
        trialKpis.add(kpi("AVG_CYCLE", "平均周期", cycleCount == 0 ? null
                : cycleSum.divide(BigDecimal.valueOf(cycleCount), 2, RoundingMode.HALF_UP), UNIT_DAY,
                null, UNIT_DAY, "模拟补充；仅已放行项目平均实际周期"));
        trialKpis.add(kpi("FIRST_YIELD", "首月良率", percent(ratio(firstPassed, firstChecked)),
                UNIT_PERCENT, null, UNIT_PP, "模拟补充；仅已转量产模拟验证批次"));
        ChapterFacts.Series trialSeries = new ChapterFacts.Series("试产转量产周期：实际与计划", UNIT_DAY,
                trialLabels, List.of(new ChapterFacts.NamedSeries("计划周期", planCycles),
                        new ChapterFacts.NamedSeries("实际", actualCycles)), SHEET_TRIAL);
        ChapterFacts.Table trialTable = new ChapterFacts.Table("试产转量产进度",
                List.of("产品 / 批次", "状态", "计划周期（天）", "实际周期（天）", "超期天数",
                        "首月量产良率", "异常说明", "改善措施"), trialRows,
                trialRows.isEmpty() ? MISSING_REASON : "");
        String trialConclusion = "结论在试产品 " + inTrial + " 款；转量产 " + releasedCount
                + " 款；首月良率 " + format(percent(ratio(firstPassed, firstChecked)))
                + " %。转量产率按已放行且有量产验证的批次口径。";
        ChapterFacts trialPage = new ChapterFacts(trialKpis, List.of(), List.of(trialSeries),
                List.of(trialTable), issues, List.of(), List.of(), sources(ctx, SHEET_TRIAL));
        return chapter(List.of(
                new ChapterFacts.PageBlock("production", "完工入库达成", conclusion, page),
                new ChapterFacts.PageBlock("delivery", "订单交付达成", deliveryConclusion, deliveryPage),
                new ChapterFacts.PageBlock("trial", "试产转量产", trialConclusion, trialPage)),
                issues, sources(ctx, SHEET_WORK_ORDER));
    }

    private boolean released(Map<String, String> row, String monthEnd) {
        String date = row.get("实际放行日期");
        return date != null && !date.isBlank() && date.substring(0, 10).compareTo(monthEnd) <= 0;
    }

    private String lineOfOrder(ReportChapterComposer.Context ctx, String orderNo) {
        if (orderNo == null) return null;
        for (Map<String, String> row : ctx.reader().rows(SHEET_WORK_ORDER, ctx.period())) {
            if (orderNo.equals(row.get("生产工单号"))) return row.get("产线编码");
        }
        return null;
    }


    // ===== chapter 03: margin / material / savings / labor / energy / cost-projects =====

    private ChapterFacts cost(ReportChapterComposer.Context ctx, List<ChapterFacts.Issue> issues) {
        List<Map<String, String>> settlement = ctx.reader().rows(SHEET_SETTLEMENT, ctx.period());
        List<Map<String, String>> priorSettlement = ctx.reader().rows(SHEET_SETTLEMENT,
                previousMonth(ctx.period()));
        BigDecimal curOutput = sumField(settlement, "产量");
        BigDecimal priorOutput = sumField(priorSettlement, "产量");
        BigDecimal curMargin = sumField(settlement, "制造域毛利");
        BigDecimal priorMargin = sumField(priorSettlement, "制造域毛利");
        BigDecimal curRevenue = sumField(settlement, "内部结算收入");
        BigDecimal priorRevenue = sumField(priorSettlement, "内部结算收入");
        BigDecimal curCost = sumField(settlement, "制造成本");
        BigDecimal priorCost = sumField(priorSettlement, "制造成本");
        BigDecimal priorUnitMargin = ratio(priorMargin, priorOutput);
        BigDecimal priceDelta = delta(ratio(curRevenue, curOutput), ratio(priorRevenue, priorOutput));
        BigDecimal unitCostDelta = delta(ratio(curCost, curOutput), ratio(priorCost, priorOutput));
        BigDecimal volumeEffect = multiply(delta(curOutput, priorOutput), priorUnitMargin);
        BigDecimal priceEffect = multiply(curOutput, priceDelta);
        BigDecimal costEffect = multiply(curOutput, unitCostDelta) == null ? null
                : multiply(curOutput, unitCostDelta).negate();
        Map<String, BigDecimal> wide = wideRow(ctx, ctx.period());
        Map<String, BigDecimal> priorWide = wideRow(ctx, previousMonth(ctx.period()));
        List<ChapterFacts.Kpi> marginKpis = new ArrayList<>();
        marginKpis.add(kpi("VOLUME_EFFECT", "量差贡献", round2(volumeEffect), UNIT_YUAN, null,
                UNIT_YUAN, "模拟补充；产量变动×同期单位管理毛利"));
        marginKpis.add(kpi("PRICE_EFFECT", "价差贡献", round2(priceEffect), UNIT_YUAN, null, UNIT_YUAN,
                "模拟补充；本期产量×内部结算均价变动"));
        marginKpis.add(kpi("COST_EFFECT", "成本差贡献", round2(costEffect), UNIT_YUAN, null, UNIT_YUAN,
                "模拟补充；-本期产量×单位制造成本变动"));
        marginKpis.add(kpi("GM", "企业毛利（经营背景）", wan(metric(ctx, "GM")), UNIT_WAN, null,
                UNIT_WAN, "制造域独立毛利仍待内部核算边界"));
        ChapterFacts.Series bridge = new ChapterFacts.Series("制造域管理毛利同比桥", UNIT_WAN,
                List.of("上月制造域毛利", "量差贡献", "价差贡献", "成本差贡献", "本月制造域毛利"),
                List.of(new ChapterFacts.NamedSeries("毛利 / 影响", java.util.Arrays.asList(
                        wan(priorMargin), wan(volumeEffect), wan(priceEffect), wan(costEffect),
                        wan(curMargin)))), SHEET_SETTLEMENT);
        Map<String, BigDecimal> curUnitByProduct = unitCostByProduct(settlement);
        Map<String, BigDecimal> priorUnitByProduct = unitCostByProduct(priorSettlement);
        List<String> productLabels = new ArrayList<>(curUnitByProduct.keySet());
        List<BigDecimal> productDeltas = new ArrayList<>();
        for (String product : productLabels) {
            productDeltas.add(round2(delta(curUnitByProduct.get(product),
                    priorUnitByProduct.get(product))));
        }
        ChapterFacts.Series unitDelta = new ChapterFacts.Series("单台成本变化：同产品与结构",
                UNIT_PER_UNIT, productLabels, List.of(new ChapterFacts.NamedSeries("成本变化",
                        productDeltas)), SHEET_SETTLEMENT);
        List<List<String>> costRows = List.of(
                List.of("材料", format(priorWide.get("单台材料")), format(wide.get("单台材料")),
                        format(delta(wide.get("单台材料"), priorWide.get("单台材料")))),
                List.of("人工", format(priorWide.get("单台人工")), format(wide.get("单台人工")),
                        format(delta(wide.get("单台人工"), priorWide.get("单台人工")))),
                List.of("制造费", format(ratio(priorWide.get("制造费"), priorWide.get("产量"))),
                        format(ratio(wide.get("制造费"), wide.get("产量"))),
                        format(delta(ratio(wide.get("制造费"), wide.get("产量")),
                                ratio(priorWide.get("制造费"), priorWide.get("产量"))))));
        ChapterFacts.Table costTable = new ChapterFacts.Table("每合格台成本环比拆解",
                List.of("项目", "上月元/台", "本月元/台", "变化元/台"), costRows, "");
        String marginConclusion = "结论制造域毛利 " + format(wan(curMargin)) + " 万元；量差贡献 "
                + format(round2(volumeEffect)) + " 元、价差贡献 " + format(round2(priceEffect))
                + " 元、成本差贡献 " + format(round2(costEffect)) + " 元。内部结算口径，不并入企业毛利。";
        ChapterFacts marginPage = new ChapterFacts(marginKpis, List.of(), List.of(bridge, unitDelta),
                List.of(costTable), issues, List.of(), List.of(), sources(ctx, SHEET_SETTLEMENT));

        List<Map<String, String>> drivers = ctx.reader().rows(SHEET_COST_DRIVER, ctx.period());
        List<Map<String, String>> materialDrivers = ctx.reader().rows(SHEET_MATERIAL_DRIVER,
                ctx.period());
        List<ChapterFacts.Kpi> materialKpis = new ArrayList<>();
        materialKpis.add(kpi("UNIT_MATERIAL", "单台材料", round2(wide.get("单台材料")), UNIT_PER_UNIT,
                null, UNIT_PER_UNIT, "生产工单实际材料 / 最终合格完工量"));
        materialKpis.add(driverKpi(drivers, "市场涨价", "模拟补充；模拟市场指数因素"));
        materialKpis.add(driverKpi(drivers, "采购降本", "模拟补充；模拟合同节约，节约为正"));
        materialKpis.add(driverKpi(drivers, "用量降本", "模拟补充；用量及结构残差；负数表示增本"));
        ChapterFacts.Series materialBridge = new ChapterFacts.Series("单台材料同比因素桥", UNIT_PER_UNIT,
                List.of("上月单台材料", "市场涨价", "采购降本", "用量降本", "本月单台材料"),
                List.of(new ChapterFacts.NamedSeries("成本 / 影响", java.util.Arrays.asList(
                        round2(priorWide.get("单台材料")), driverValue(drivers, "市场涨价"),
                        driverValue(drivers, "采购降本"), driverValue(drivers, "用量降本"),
                        round2(wide.get("单台材料"))))), SHEET_COST_DRIVER);
        List<String> materialLabels = new ArrayList<>();
        List<BigDecimal> materialValues = new ArrayList<>();
        List<List<String>> materialRows = new ArrayList<>();
        for (Map<String, String> row : materialDrivers) {
            materialLabels.add(row.get("产品编码"));
            materialValues.add(round2(num(row.get("单台材料"))));
            materialRows.add(List.of(text(row, "产品编码"), text(row, "签收量"), text(row, "单台材料"),
                    text(row, "同比变动"), text(row, "用量结构因素"), text(row, "价格因素")));
        }
        ChapterFacts.Series materialBars = new ChapterFacts.Series("签收口径产品单台材料", UNIT_PER_UNIT,
                materialLabels, List.of(new ChapterFacts.NamedSeries("单台材料", materialValues)),
                SHEET_MATERIAL_DRIVER);
        ChapterFacts.Table materialTable = new ChapterFacts.Table("TOP10 销量产品材料因素变动",
                List.of("产品", "签收量（台）", "签收口径单台材料（元）", "同比变动（元/台）",
                        "用量因素（元/台）", "价格因素（元/台）"), materialRows,
                materialRows.isEmpty() ? MISSING_REASON : "");
        String materialConclusion = "结论单台材料 " + format(round2(wide.get("单台材料")))
                + " 元/台。超耗 = 实际用量 − 同产量标准用量，模拟因素与领料超耗分开核实。";
        ChapterFacts materialPage = new ChapterFacts(materialKpis, List.of(),
                List.of(materialBridge, materialBars), List.of(materialTable), issues, List.of(),
                List.of(), sources(ctx, SHEET_MATERIAL_DRIVER));

        List<Map<String, String>> methods = ctx.reader().rows(SHEET_SAVING_METHOD, ctx.period());
        List<Map<String, String>> projects = ctx.reader().rows(SHEET_SAVING_PROJECT, ctx.period());
        BigDecimal unitSaving = sumField(methods, "单台贡献");
        long vave = methods.stream().filter(row -> {
            String method = row.get("方式");
            return "VAVE".equals(method) || "材料替代".equals(method);
        }).count();
        BigDecimal yearTarget = sumField(projects, "年度目标");
        BigDecimal cumulative = sumField(projects, "累计效益");
        List<ChapterFacts.Kpi> savingKpis = new ArrayList<>();
        savingKpis.add(kpi("UNIT_SAVING", "单台贡献", round2(unitSaving), UNIT_PER_UNIT, null,
                UNIT_PER_UNIT, "模拟补充；四种方式节约单价合计"));
        savingKpis.add(kpi("ANNUAL_SAVING", "年化降本", null, UNIT_YUAN, null, UNIT_YUAN,
                "缺少经审批的年度化测算，不按月效益外推"));
        savingKpis.add(kpi("VAVE", "VAVE 落地", BigDecimal.valueOf(vave), UNIT_ITEM, null, UNIT_ITEM,
                "模拟补充；VAVE及材料替代两类模拟验证"));
        savingKpis.add(kpi("SAVING_RATE", "降本达成率", percent(ratio(cumulative, yearTarget)),
                UNIT_PERCENT, null, UNIT_PP, "模拟补充；项目验证累计/年度模拟目标"));
        List<String> methodLabels = new ArrayList<>();
        List<BigDecimal> methodValues = new ArrayList<>();
        List<List<String>> methodRows = new ArrayList<>();
        for (Map<String, String> row : methods) {
            methodLabels.add(row.get("方式"));
            methodValues.add(round2(num(row.get("单台贡献"))));
            methodRows.add(List.of(text(row, "方式"), text(row, "单台贡献"), text(row, "本月执行量"),
                    text(row, "本月节约"), text(row, "验证状态")));
        }
        ChapterFacts.Series savingStack = new ChapterFacts.Series("材料降本方式单台节约", UNIT_PER_UNIT,
                methodLabels, List.of(new ChapterFacts.NamedSeries("单台贡献", methodValues)),
                SHEET_SAVING_METHOD);
        List<List<String>> projectRows = new ArrayList<>();
        for (Map<String, String> row : projects) {
            projectRows.add(List.of(text(row, "项目名称"), text(row, "年度目标"), text(row, "项目类型"),
                    text(row, "累计效益"),
                    format(percent(ratio(num(row.get("累计效益")), num(row.get("年度目标"))))),
                    text(row, "模拟验收状态")));
        }
        ChapterFacts.Table projectTable = new ChapterFacts.Table("降本项目开展情况",
                List.of("项目名称", "目标（元/年）", "降本举措", "累计实际降本（元）", "达成率", "验证状态"),
                projectRows, projectRows.isEmpty() ? MISSING_REASON : "");
        ChapterFacts.Table methodTable = new ChapterFacts.Table("降本方式单台贡献",
                List.of("方式", "单台贡献（元/台）", "本月执行量", "本月节约（元）", "验证状态"), methodRows,
                methodRows.isEmpty() ? MISSING_REASON : "");
        String savingConclusion = "结论单台贡献 " + format(round2(unitSaving)) + " 元/台；VAVE 落地 "
                + vave + " 项。预计节约与已实现分列，避免重复扣减成本；项数与金额贡献各自口径。";
        ChapterFacts savingPage = new ChapterFacts(savingKpis, List.of(), List.of(savingStack),
                List.of(projectTable, methodTable), issues, List.of(), List.of(),
                sources(ctx, SHEET_SAVING_METHOD));

        List<ChapterFacts.Kpi> laborKpis = new ArrayList<>();
        laborKpis.add(kpi("UNIT_LABOR", "单台人工", round2(wide.get("单台人工")), UNIT_PER_UNIT, null,
                UNIT_PER_UNIT, "生产工单人工 / 合格完工量"));
        laborKpis.add(driverKpi(drivers, "效率改善", "模拟补充；设备/标准工时/工艺/多能工影响合计"));
        laborKpis.add(driverKpi(drivers, "加班费影响", "模拟补充；模拟同比因素桥"));
        laborKpis.add(driverKpi(drivers, "新员工影响", "模拟补充；人员及结构剩余影响，非个人责任认定"));
        laborKpis.add(kpi("OVERTIME_PAY", "已登记生产加班工资", null, UNIT_YUAN, null, UNIT_YUAN,
                "工资台账待取数；不可当作同比加班费影响"));
        ChapterFacts.Series laborBridge = new ChapterFacts.Series("单台人工同比因素桥", UNIT_PER_UNIT,
                List.of("上月单台人工", "效率改善", "加班费影响", "新员工影响", "本月单台人工"),
                List.of(new ChapterFacts.NamedSeries("人工 / 影响", java.util.Arrays.asList(
                        round2(priorWide.get("单台人工")), driverValue(drivers, "效率改善"),
                        driverValue(drivers, "加班费影响"), driverValue(drivers, "新员工影响"),
                        round2(wide.get("单台人工"))))), SHEET_COST_DRIVER);
        List<List<String>> laborRows = new ArrayList<>();
        for (Map<String, String> row : drivers) {
            laborRows.add(List.of(text(row, "因素"), text(row, "影响_元每台"), text(row, "基准期"),
                    text(row, "依据")));
        }
        ChapterFacts.Table laborTable = new ChapterFacts.Table("单台人工因素分解",
                List.of("因素", "影响（元/台）", "基准期", "依据"), laborRows,
                laborRows.isEmpty() ? MISSING_REASON : "");
        String laborConclusion = "结论单台人工 " + format(round2(wide.get("单台人工")))
                + " 元/台。工资台账加班额与因素影响分开，不混用。";
        ChapterFacts laborPage = new ChapterFacts(laborKpis, List.of(), List.of(laborBridge),
                List.of(laborTable), issues, List.of(), List.of(), sources(ctx, SHEET_COST_DRIVER));

        List<Map<String, String>> energyBudget = ctx.reader().rows(SHEET_ENERGY_BUDGET, ctx.period());
        BigDecimal electricityCost = wide.get("电费");
        BigDecimal waterCost = wide.get("水费");
        BigDecimal gasCost = wide.get("气费");
        BigDecimal energyTotal = electricityCost == null || waterCost == null || gasCost == null
                ? null : electricityCost.add(waterCost).add(gasCost);
        Map<String, String> electricity = energyRow(energyBudget, "电");
        List<ChapterFacts.Kpi> energyKpis = new ArrayList<>();
        energyKpis.add(kpi("UNIT_ENERGY", "单台能耗", round2(ratio(energyTotal, wide.get("产量"))),
                UNIT_PER_UNIT, null, UNIT_PER_UNIT, "模拟补充；水电气均在既有制造费用范围内"));
        energyKpis.add(kpi("UNIT_ELECTRICITY", "电费单台", round2(wide.get("电费单台")), UNIT_PER_UNIT,
                null, UNIT_PER_UNIT, "电费按分表用量乘单价求和"));
        energyKpis.add(kpi("BUDGET_RATE", "年度电费预算完成率",
                percent(ratio(num(electricity.get("年内费用")), num(electricity.get("年度预算")))),
                UNIT_PERCENT, null, UNIT_PP, "模拟补充；年内累计电费/年度模拟预算"));
        energyKpis.add(kpi("UNIT_ELEC_YOY", "单台电费同比", null, UNIT_PER_UNIT, null, UNIT_PER_UNIT,
                "同期模拟基准待取数"));
        ChapterFacts.Series elecTrend = monthSeries(ctx, "单台电费六个月趋势", UNIT_PER_UNIT,
                month -> round2(wideRow(ctx, month).get("电费单台")), "computed:monthly-basis");
        List<String> energyLabels = new ArrayList<>();
        List<BigDecimal> energyValues = new ArrayList<>();
        List<List<String>> energyRows = new ArrayList<>();
        for (Map<String, String> row : energyBudget) {
            energyLabels.add(row.get("能源"));
            energyValues.add(num(row.get("本月费用")));
            energyRows.add(List.of(text(row, "能源"), text(row, "年度预算"), text(row, "年内费用"),
                    text(row, "预算完成率"), text(row, "单台费用"), text(row, "单台同比"), text(row, "口径")));
        }
        ChapterFacts.Series energyRing = new ChapterFacts.Series("水电气能耗结构", UNIT_YUAN,
                energyLabels, List.of(new ChapterFacts.NamedSeries("本月费用", energyValues)),
                SHEET_ENERGY_BUDGET);
        ChapterFacts.Table energyTable = new ChapterFacts.Table("能耗结构",
                List.of("能源", "年度预算（元）", "截止当月累计实际（元）", "预算完成率", "单台（元/台）",
                        "同比（元/台）", "预警状态"), energyRows, energyRows.isEmpty() ? MISSING_REASON : "");
        String energyConclusion = "结论单台能耗 " + format(round2(ratio(energyTotal, wide.get("产量"))))
                + " 元/台；电费单台 " + format(round2(wide.get("电费单台")))
                + " 元/台。水气为既有制造费用内的模拟细分，不增加总成本。";
        ChapterFacts energyPage = new ChapterFacts(energyKpis, List.of(), List.of(elecTrend, energyRing),
                List.of(energyTable), issues, List.of(), List.of(), sources(ctx, SHEET_ENERGY_BUDGET));

        List<Map<String, String>> benefits = ctx.reader().rows(SHEET_BENEFIT_MONTHLY, null);
        BigDecimal cumulativeBenefit = BigDecimal.ZERO;
        BigDecimal monthBenefit = BigDecimal.ZERO;
        Map<String, BigDecimal> benefitByProject = new LinkedHashMap<>();
        for (Map<String, String> row : benefits) {
            String benefitMonth = row.get("效益月份");
            BigDecimal amount = num(row.get("效益金额"));
            if (benefitMonth == null || amount == null || benefitMonth.compareTo(ctx.period()) > 0) {
                continue;
            }
            cumulativeBenefit = cumulativeBenefit.add(amount);
            if (benefitMonth.equals(ctx.period())) monthBenefit = monthBenefit.add(amount);
            benefitByProject.merge(row.get("项目编号"), amount, BigDecimal::add);
        }
        long projectCount = projects.stream().map(row -> row.get("项目编号")).distinct().count();
        List<ChapterFacts.Kpi> projectKpis = new ArrayList<>();
        projectKpis.add(kpi("YEAR_TARGET", "年度降本目标", yearTarget, UNIT_YUAN, null, UNIT_YUAN,
                "模拟补充；六类项目年度模拟目标合计"));
        projectKpis.add(kpi("CUMULATIVE", "累计降本", cumulativeBenefit, UNIT_YUAN, null, UNIT_YUAN,
                "模拟补充；效益月账逐月验证合计"));
        projectKpis.add(kpi("MONTH_SAVING", "本月降本", monthBenefit, UNIT_YUAN, null, UNIT_YUAN,
                "模拟补充；当月效益验证月账"));
        projectKpis.add(kpi("PROJECT_COUNT", "在册项目", BigDecimal.valueOf(projectCount), UNIT_ITEM,
                null, UNIT_ITEM, "模拟补充；独立项目编号去重"));
        Map<String, BigDecimal> targetByType = new LinkedHashMap<>();
        Map<String, BigDecimal> benefitByType = new LinkedHashMap<>();
        Map<String, String> typeOfProject = new LinkedHashMap<>();
        for (Map<String, String> row : projects) {
            typeOfProject.put(row.get("项目编号"), row.get("项目类型"));
            targetByType.merge(row.get("项目类型"),
                    num(row.get("年度目标")) == null ? BigDecimal.ZERO : num(row.get("年度目标")),
                    BigDecimal::add);
        }
        for (Map.Entry<String, BigDecimal> entry : benefitByProject.entrySet()) {
            String type = typeOfProject.getOrDefault(entry.getKey(), "其他");
            benefitByType.merge(type, entry.getValue(), BigDecimal::add);
        }
        List<String> typeLabels = new ArrayList<>(targetByType.keySet());
        List<BigDecimal> targetValues = new ArrayList<>();
        List<BigDecimal> benefitValues = new ArrayList<>();
        List<List<String>> progressRows = new ArrayList<>();
        for (String type : typeLabels) {
            targetValues.add(targetByType.get(type));
            benefitValues.add(benefitByType.getOrDefault(type, BigDecimal.ZERO));
            progressRows.add(List.of(type, format(targetByType.get(type)),
                    format(benefitByType.getOrDefault(type, BigDecimal.ZERO)),
                    format(percent(ratio(benefitByType.getOrDefault(type, BigDecimal.ZERO),
                            targetByType.get(type)))), "", ""));
        }
        ChapterFacts.Series projectBullet = new ChapterFacts.Series("各类降本年度目标与累计验证效益",
                UNIT_YUAN, typeLabels, List.of(new ChapterFacts.NamedSeries("年度模拟目标", targetValues),
                        new ChapterFacts.NamedSeries("累计模拟效益", benefitValues)), SHEET_SAVING_PROJECT);
        ChapterFacts.Table progressTable = new ChapterFacts.Table("降本项目进展",
                List.of("项目类型", "年度目标（元）", "本月达成（元）", "累计完成（元）", "项目进度", "项目卡点"),
                progressRows, progressRows.isEmpty() ? MISSING_REASON : "");
        String projectConclusion = "结论年度降本目标 " + format(yearTarget) + " 元；累计降本 "
                + format(cumulativeBenefit) + " 元；本月降本 " + format(monthBenefit) + " 元。未验证项目单列。";
        ChapterFacts projectPage = new ChapterFacts(projectKpis, List.of(), List.of(projectBullet),
                List.of(progressTable), issues, List.of(), List.of(), sources(ctx, SHEET_BENEFIT_MONTHLY));
        return chapter(List.of(
                new ChapterFacts.PageBlock("margin", "毛利因素分析", marginConclusion, marginPage),
                new ChapterFacts.PageBlock("material", "单台材料", materialConclusion, materialPage),
                new ChapterFacts.PageBlock("savings", "材料降本 & VAVE", savingConclusion, savingPage),
                new ChapterFacts.PageBlock("labor", "单台人工", laborConclusion, laborPage),
                new ChapterFacts.PageBlock("energy", "制费——能耗", energyConclusion, energyPage),
                new ChapterFacts.PageBlock("cost-projects", "降本项目", projectConclusion, projectPage)),
                issues, sources(ctx, SHEET_SETTLEMENT));
    }

    private Map<String, BigDecimal> unitCostByProduct(List<Map<String, String>> settlement) {
        Map<String, BigDecimal> costByProduct = new LinkedHashMap<>();
        Map<String, BigDecimal> outputByProduct = new LinkedHashMap<>();
        for (Map<String, String> row : settlement) {
            String product = row.get("产品编码");
            costByProduct.merge(product, num(row.get("制造成本")) == null ? BigDecimal.ZERO
                    : num(row.get("制造成本")), BigDecimal::add);
            outputByProduct.merge(product, num(row.get("产量")) == null ? BigDecimal.ZERO
                    : num(row.get("产量")), BigDecimal::add);
        }
        Map<String, BigDecimal> unit = new LinkedHashMap<>();
        for (String product : costByProduct.keySet()) {
            unit.put(product, ratio(costByProduct.get(product), outputByProduct.get(product)));
        }
        return unit;
    }

    private ChapterFacts.Kpi driverKpi(List<Map<String, String>> drivers, String factor, String formula) {
        return kpi(factor, factor, driverValue(drivers, factor), UNIT_PER_UNIT, null, UNIT_PER_UNIT,
                formula);
    }

    private BigDecimal driverValue(List<Map<String, String>> drivers, String factor) {
        for (Map<String, String> row : drivers) {
            if (factor.equals(row.get("因素"))) return round2(num(row.get("影响_元每台")));
        }
        return null;
    }

    private Map<String, String> energyRow(List<Map<String, String>> rows, String energy) {
        for (Map<String, String> row : rows) {
            if (energy.equals(row.get("能源"))) return row;
        }
        return java.util.Collections.emptyMap();
    }


    // ===== chapter 04: quality / efficiency / abnormal hours / abnormal orders / inventory =====

    private ChapterFacts quality(ReportChapterComposer.Context ctx, List<ChapterFacts.Issue> issues) {
        List<Map<String, String>> expenses = ctx.reader().rows(SHEET_QUALITY_EXPENSE, ctx.period());
        BigDecimal total = sumField(expenses, "金额");
        BigDecimal internal = BigDecimal.ZERO;
        BigDecimal prevention = BigDecimal.ZERO;
        Map<String, BigDecimal> byCategory = new LinkedHashMap<>();
        List<List<String>> expenseRows = new ArrayList<>();
        for (Map<String, String> row : expenses) {
            String category = row.get("类别");
            BigDecimal amount = num(row.get("金额"));
            byCategory.merge(category, amount == null ? BigDecimal.ZERO : amount, BigDecimal::add);
            if ("内部失败".equals(category) && amount != null) internal = internal.add(amount);
            if ("预防".equals(category) && amount != null) prevention = prevention.add(amount);
            expenseRows.add(List.of(text(row, "类别"), text(row, "子项目"), text(row, "金额"),
                    format(percent(ratio(amount, total))), text(row, "来源")));
        }
        List<Map<String, String>> incoming = ctx.reader().rows(SHEET_INCOMING, ctx.period());
        BigDecimal acceptance = percent(ratio(sumField(incoming, "接收数量_件"),
                sumField(incoming, "检验数量_件")));
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(kpi("QUALITY_COST", "质量成本总额", total, UNIT_YUAN, null, UNIT_YUAN,
                "模拟补充；四类费用观察切面合计，不再次计入损益"));
        kpis.add(kpi("INTERNAL_RATE", "内部失败占比", percent(ratio(internal, total)), UNIT_PERCENT,
                null, UNIT_PP, "模拟补充；内部失败/完整模拟质量费用"));
        kpis.add(kpi("PREVENTION", "预防投入", prevention, UNIT_YUAN, null, UNIT_YUAN,
                "模拟补充；预防类模拟费用归集"));
        kpis.add(kpi("ACCEPTANCE", "来料接收率", acceptance, UNIT_PERCENT, null, UNIT_PP,
                "数量加权；非批次合格率"));
        ChapterFacts.Series ring = new ChapterFacts.Series("质量成本四分类", UNIT_YUAN,
                new ArrayList<>(byCategory.keySet()),
                List.of(new ChapterFacts.NamedSeries("金额", new ArrayList<>(byCategory.values()))),
                SHEET_QUALITY_EXPENSE);
        ChapterFacts.Table table = new ChapterFacts.Table("质量成本四类明细",
                List.of("类别", "子项目", "金额（元）", "占完整质量成本比例", "数据状态"), expenseRows,
                expenseRows.isEmpty() ? MISSING_REASON : "");
        String conclusion = "结论质量成本总额 " + format(total) + " 元；内部失败占比 "
                + format(percent(ratio(internal, total))) + " %；来料接收率 " + format(acceptance)
                + " %。质量损失率只取内部与外部失败 ÷ 签收净收入，已含索赔不重复入账。";
        ChapterFacts page = new ChapterFacts(kpis, List.of(), List.of(ring), List.of(table), issues,
                List.of(), List.of(), sources(ctx, SHEET_QUALITY_EXPENSE));

        List<Map<String, String>> equipment = ctx.reader().rows(SHEET_EQUIPMENT, ctx.period());
        BigDecimal plannedTime = sumField(equipment, "计划生产时间");
        BigDecimal runTime = sumField(equipment, "运行时间");
        BigDecimal theoreticalTotal = sumField(equipment, "理论总产量时间");
        BigDecimal theoreticalGood = sumField(equipment, "理论合格产量时间");
        Map<String, BigDecimal> wide = wideRow(ctx, ctx.period());
        List<ChapterFacts.Kpi> effKpis = new ArrayList<>();
        effKpis.add(kpi("OEE", "OEE", round4(wide.get("OEE")), UNIT_PERCENT, null, UNIT_PP,
                "理论合格时间合计 ÷ 计划时间合计，按设备时间加权"));
        effKpis.add(kpi("AVAILABILITY", "时间开动率", percent(ratio(runTime, plannedTime)),
                UNIT_PERCENT, null, UNIT_PP, "模拟补充；运行时间/计划生产时间"));
        effKpis.add(kpi("PERFORMANCE", "性能开动率", percent(ratio(theoreticalTotal, runTime)),
                UNIT_PERCENT, null, UNIT_PP, "模拟补充；理论总时间/运行时间"));
        effKpis.add(kpi("QUALITY_RATE", "合格率", percent(ratio(theoreticalGood, theoreticalTotal)),
                UNIT_PERCENT, null, UNIT_PP, "模拟补充；理论合格时间/理论总产量时间"));
        List<Map<String, String>> losses = ctx.reader().rows(SHEET_SIX_LOSSES, ctx.period());
        Map<String, BigDecimal> lossByType = new LinkedHashMap<>();
        BigDecimal lossTotal = BigDecimal.ZERO;
        for (Map<String, String> row : losses) {
            BigDecimal hours = num(row.get("损失小时"));
            lossByType.merge(row.get("损失类型"), hours == null ? BigDecimal.ZERO : hours,
                    BigDecimal::add);
            if (hours != null) lossTotal = lossTotal.add(hours);
        }
        ChapterFacts.Series lossBars = new ChapterFacts.Series("OEE 六大损失", UNIT_HOUR,
                new ArrayList<>(lossByType.keySet()),
                List.of(new ChapterFacts.NamedSeries("损失小时", new ArrayList<>(lossByType.values()))),
                SHEET_SIX_LOSSES);
        Map<String, BigDecimal> goodByLine = groupValues(ctx, SHEET_EQUIPMENT, "产线编码",
                "理论合格产量时间", ctx.period());
        Map<String, BigDecimal> planByLine = groupValues(ctx, SHEET_EQUIPMENT, "产线编码",
                "计划生产时间", ctx.period());
        List<String> lineLabels = new ArrayList<>(goodByLine.keySet());
        List<BigDecimal> oeeValues = new ArrayList<>();
        List<List<String>> logRows = new ArrayList<>();
        for (String line : lineLabels) {
            BigDecimal oee = percent(ratio(goodByLine.get(line), planByLine.get(line)));
            oeeValues.add(round4(oee));
            logRows.add(List.of(line, format(planByLine.get(line)),
                    format(groupValues(ctx, SHEET_EQUIPMENT, "产线编码", "运行时间", ctx.period())
                            .get(line)),
                    format(groupValues(ctx, SHEET_EQUIPMENT, "产线编码", "理论总产量时间", ctx.period())
                            .get(line)),
                    format(goodByLine.get(line)), format(oee)));
        }
        ChapterFacts.Series oeeRank = new ChapterFacts.Series("分产线 OEE", UNIT_PERCENT, lineLabels,
                List.of(new ChapterFacts.NamedSeries("OEE", oeeValues)), SHEET_EQUIPMENT);
        List<List<String>> elementRows = new ArrayList<>();
        for (Map<String, String> row : ctx.reader().rows(SHEET_OEE_TARGET, ctx.period())) {
            elementRows.add(List.of(text(row, "要素"), text(row, "本月"), text(row, "目标"),
                    text(row, "同期模拟基准"), text(row, "假设")));
        }
        List<List<String>> lossRows = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> entry : lossByType.entrySet()) {
            lossRows.add(List.of(entry.getKey(), format(entry.getValue()),
                    format(percent(ratio(entry.getValue(), lossTotal))), "模拟补充"));
        }
        ChapterFacts.Table elementTable = new ChapterFacts.Table("OEE 三要素",
                List.of("要素", "实际", "目标", "同期", "计算所需数据"), elementRows,
                elementRows.isEmpty() ? MISSING_REASON : "");
        ChapterFacts.Table lossTable = new ChapterFacts.Table("OEE 六大损失",
                List.of("损失类型", "损失工时", "占完整损失比例", "数据状态"), lossRows,
                lossRows.isEmpty() ? MISSING_REASON : "");
        ChapterFacts.Table logTable = new ChapterFacts.Table("设备运行日志 · 全精度工时汇总",
                List.of("产线", "计划小时", "运行小时", "理论小时", "良品理想小时", "OEE（%）"), logRows,
                logRows.isEmpty() ? MISSING_REASON : "");
        String effConclusion = "结论 OEE " + format(round4(wide.get("OEE")))
                + " %；时间开动率 " + format(percent(ratio(runTime, plannedTime))) + " %。工时不预先取整。";
        ChapterFacts effPage = new ChapterFacts(effKpis, List.of(), List.of(lossBars, oeeRank),
                List.of(elementTable, lossTable, logTable), issues, List.of(), List.of(),
                sources(ctx, SHEET_EQUIPMENT));

        List<Map<String, String>> abnormal = ctx.reader().rows(SHEET_ABNORMAL_HOURS, ctx.period());
        BigDecimal hoursTotal = sumField(abnormal, "工时");
        BigDecimal priorHours = sumField(abnormal, "上月工时");
        BigDecimal waiting = BigDecimal.ZERO;
        BigDecimal rework = BigDecimal.ZERO;
        Map<String, BigDecimal> hoursByType = new LinkedHashMap<>();
        Map<String, BigDecimal> costByType = new LinkedHashMap<>();
        Map<String, String> rateByType = new LinkedHashMap<>();
        List<List<String>> abnormalRows = new ArrayList<>();
        for (Map<String, String> row : abnormal) {
            String type = row.get("类型");
            BigDecimal hours = num(row.get("工时"));
            hoursByType.merge(type, hours == null ? BigDecimal.ZERO : hours, BigDecimal::add);
            costByType.merge(type, num(row.get("成本")) == null ? BigDecimal.ZERO : num(row.get("成本")),
                    BigDecimal::add);
            rateByType.putIfAbsent(type, text(row, "时薪"));
            if ("待料".equals(type) && hours != null) waiting = waiting.add(hours);
            if ("返工".equals(type) && hours != null) rework = rework.add(hours);
        }
        for (Map.Entry<String, BigDecimal> entry : hoursByType.entrySet()) {
            abnormalRows.add(List.of(entry.getKey(), format(entry.getValue()),
                    format(percent(ratio(entry.getValue(), hoursTotal))),
                    rateByType.getOrDefault(entry.getKey(), ""),
                    format(costByType.get(entry.getKey()))));
        }
        List<ChapterFacts.Kpi> abnormalKpis = new ArrayList<>();
        abnormalKpis.add(kpi("ABNORMAL_HOURS", "异常工时总数", hoursTotal, UNIT_HOUR, null, UNIT_HOUR,
                "模拟补充；完整模拟分类日志"));
        abnormalKpis.add(kpi("WAITING_RATE", "待料占比", percent(ratio(waiting, hoursTotal)),
                UNIT_PERCENT, null, UNIT_PP, "模拟补充；待料工时/完整异常工时"));
        abnormalKpis.add(kpi("REWORK", "返工工时", rework, UNIT_HOUR, null, UNIT_HOUR,
                "模拟补充；返工类工时"));
        abnormalKpis.add(kpi("HOURS_MOM", "工时环比变化",
                percent(ratio(delta(hoursTotal, priorHours), priorHours)), UNIT_PERCENT, null,
                UNIT_PP, "模拟补充；本月完整分类与上月模拟基准比较"));
        ChapterFacts.Series abnormalStack = new ChapterFacts.Series("异常工时结构", UNIT_HOUR,
                new ArrayList<>(hoursByType.keySet()),
                List.of(new ChapterFacts.NamedSeries("工时", new ArrayList<>(hoursByType.values()))),
                SHEET_ABNORMAL_HOURS);
        ChapterFacts.Table abnormalTable = new ChapterFacts.Table("异常工时与成本",
                List.of("类型", "工时", "占比", "时薪", "对应成本"), abnormalRows,
                abnormalRows.isEmpty() ? MISSING_REASON : "");
        String abnormalConclusion = "结论异常工时总数 " + format(hoursTotal) + " 小时；待料占比 "
                + format(percent(ratio(waiting, hoursTotal))) + " %。已计入工单的成本不再扣减。";
        ChapterFacts abnormalPage = new ChapterFacts(abnormalKpis, List.of(), List.of(abnormalStack),
                List.of(abnormalTable), issues, List.of(), List.of(), sources(ctx, SHEET_ABNORMAL_HOURS));

        List<Map<String, String>> abnormalOrders = ctx.reader().rows(SHEET_ABNORMAL_ORDERS, ctx.period());
        long orderCount = abnormalOrders.stream().map(row -> row.get("生产工单号")).distinct().count();
        Map<String, java.util.Set<String>> ordersByType = new LinkedHashMap<>();
        for (Map<String, String> row : abnormalOrders) {
            ordersByType.computeIfAbsent(row.get("类型"), ignored -> new java.util.LinkedHashSet<>())
                    .add(row.get("生产工单号"));
        }
        Map<String, Long> countByType = new LinkedHashMap<>();
        for (Map.Entry<String, java.util.Set<String>> entry : ordersByType.entrySet()) {
            countByType.put(entry.getKey(), (long) entry.getValue().size());
        }
        long inserted = countByType.getOrDefault("插单", 0L);
        long materialShort = countByType.getOrDefault("物料不齐", 0L);
        long planChanged = countByType.getOrDefault("计划变更", 0L);
        List<ChapterFacts.Kpi> orderKpis = new ArrayList<>();
        orderKpis.add(kpi("ABNORMAL_ORDERS", "异常工单", BigDecimal.valueOf(orderCount), "张", null,
                "张", "模拟补充；工单号去重的模拟异常分类"));
        orderKpis.add(kpi("INSERTED_RATE", "插单占比",
                percent(ratio(BigDecimal.valueOf(inserted), BigDecimal.valueOf(orderCount))),
                UNIT_PERCENT, null, UNIT_PP, "模拟补充；插单工单数/异常工单数"));
        orderKpis.add(kpi("MATERIAL_SHORT", "物料不齐工单", BigDecimal.valueOf(materialShort), "张",
                null, "张", "模拟补充；统一工单分类"));
        orderKpis.add(kpi("PLAN_CHANGED", "计划变更工单", BigDecimal.valueOf(planChanged), "张", null,
                "张", "模拟补充；统一工单分类"));
        List<String> typeLabels = new ArrayList<>(countByType.keySet());
        List<BigDecimal> typeValues = new ArrayList<>();
        for (String type : typeLabels) typeValues.add(BigDecimal.valueOf(countByType.get(type)));
        ChapterFacts.Series orderColumns = new ChapterFacts.Series("异常工单类型", "张", typeLabels,
                List.of(new ChapterFacts.NamedSeries("工单数", typeValues)), SHEET_ABNORMAL_ORDERS);
        List<List<String>> orderRows = new ArrayList<>();
        for (Map<String, String> row : abnormalOrders) {
            orderRows.add(List.of(text(row, "生产工单号"), text(row, "类型"), text(row, "说明"),
                    text(row, "责任部门")));
        }
        ChapterFacts.Table orderTable = new ChapterFacts.Table("模拟异常工单",
                List.of("工单", "类型", "说明", "部门"), orderRows,
                orderRows.isEmpty() ? MISSING_REASON : "");
        String orderConclusion = "结论异常工单 " + orderCount + " 张；插单占比 "
                + format(percent(ratio(BigDecimal.valueOf(inserted), BigDecimal.valueOf(orderCount))))
                + " %。多条异常按工单去重计单数。";
        ChapterFacts orderPage = new ChapterFacts(orderKpis, List.of(), List.of(orderColumns),
                List.of(orderTable), issues, List.of(), List.of(), sources(ctx, SHEET_ABNORMAL_ORDERS));

        List<Map<String, String>> batches = ctx.reader().rows(SHEET_INVENTORY_BATCH, ctx.period());
        BigDecimal batchTotal = sumField(batches, "结存金额");
        BigDecimal over30 = BigDecimal.ZERO;
        BigDecimal over90 = BigDecimal.ZERO;
        BigDecimal cancelImpact = BigDecimal.ZERO;
        BigDecimal[] segments = new BigDecimal[5];
        java.util.Arrays.fill(segments, BigDecimal.ZERO);
        for (Map<String, String> row : batches) {
            BigDecimal days = num(row.get("库龄天数"));
            BigDecimal amount = num(row.get("结存金额"));
            BigDecimal impact = num(row.get("订单取消影响金额"));
            if (impact != null) cancelImpact = cancelImpact.add(impact);
            if (days == null || amount == null) continue;
            if (days.compareTo(new BigDecimal("30")) > 0) over30 = over30.add(amount);
            if (days.compareTo(new BigDecimal("90")) > 0) over90 = over90.add(amount);
            int index = days.compareTo(new BigDecimal("30")) <= 0 ? 0
                    : days.compareTo(new BigDecimal("60")) <= 0 ? 1
                    : days.compareTo(new BigDecimal("89")) <= 0 ? 2
                    : days.compareTo(new BigDecimal("180")) <= 0 ? 3 : 4;
            segments[index] = segments[index].add(amount);
        }
        List<ChapterFacts.Kpi> invKpis = new ArrayList<>();
        invKpis.add(kpi("MATERIAL_STOCK", "材料库存总额", batchTotal, UNIT_YUAN, null, UNIT_YUAN,
                "模拟补充；完整批次与源库存余额勾稽"));
        invKpis.add(kpi("OVER30", "超30天样本余额", over30, UNIT_YUAN, null, UNIT_YUAN,
                "模拟补充；完整补充批次库龄"));
        invKpis.add(kpi("OVER90", "90天以上样本余额", over90, UNIT_YUAN, null, UNIT_YUAN,
                "模拟补充；对应库龄无余额时为0"));
        invKpis.add(kpi("CANCEL_IMPACT", "订单取消呆滞", cancelImpact, UNIT_YUAN, null, UNIT_YUAN,
                "模拟补充；模拟取消影响归因，非真实原因认定"));
        String[] segmentLabels = {"0–30天", "31–60天", "61–89天", "90–180天", "181天及以上"};
        List<BigDecimal> segmentValues = new ArrayList<>();
        List<List<String>> segmentRows = new ArrayList<>();
        for (int i = 0; i < segments.length; i++) {
            segmentValues.add(wan(segments[i]));
            segmentRows.add(List.of(segmentLabels[i], format(segments[i]),
                    format(percent(ratio(segments[i], batchTotal))), "模拟补充样本"));
        }
        ChapterFacts.Series agingStack = new ChapterFacts.Series("完整补充批次库龄结构", UNIT_WAN,
                List.of(segmentLabels), List.of(new ChapterFacts.NamedSeries("结存金额", segmentValues)),
                SHEET_INVENTORY_BATCH);
        ChapterFacts.Table agingTable = new ChapterFacts.Table("库龄分析（本月末专项样本）",
                List.of("库龄区间", "样本金额（元）", "占样本余额", "需求与处置状态"), segmentRows, "");
        String invConclusion = "结论材料库存总额 " + format(batchTotal) + " 元；超30天样本余额 "
                + format(over30) + " 元。专项样本只计算对应批次，与源库存余额勾稽。";
        ChapterFacts invPage = new ChapterFacts(invKpis, List.of(), List.of(agingStack),
                List.of(agingTable), issues, List.of(), List.of(), sources(ctx, SHEET_INVENTORY_BATCH));
        return chapter(List.of(
                new ChapterFacts.PageBlock("quality", "质量成本", conclusion, page),
                new ChapterFacts.PageBlock("efficiency", "生产效率", effConclusion, effPage),
                new ChapterFacts.PageBlock("abnormal-hours", "异常工时", abnormalConclusion,
                        abnormalPage),
                new ChapterFacts.PageBlock("abnormal-orders", "异常工单", orderConclusion, orderPage),
                new ChapterFacts.PageBlock("inventory", "材料库存", invConclusion, invPage)),
                issues, sources(ctx, SHEET_QUALITY_EXPENSE));
    }

    // ===== chapter 05: actions / support / forecast / followup =====

    private ChapterFacts actions(ReportChapterComposer.Context ctx, List<ChapterFacts.Issue> issues) {
        List<List<String>> measureRows = new ArrayList<>();
        for (Map<String, String> row : ctx.reader().rows(SHEET_MEASURE, null)) {
            if (!D06_DEPT.equals(row.get("主责部门编码"))) continue;
            measureRows.add(List.of(text(row, "行动编码"), text(row, "问题描述"),
                    text(row, "主责部门编码"), text(row, "截止日期"), text(row, "状态"),
                    text(row, "验收指标")));
        }
        List<List<String>> issueRows = new ArrayList<>();
        for (ChapterFacts.Issue issue : issues) {
            issueRows.add(List.of(issue.name() + " / " + issue.objectKey(), format(issue.observed()),
                    issue.explanation(), issue.suggestion(), String.join("/", issue.owners())));
        }
        List<ChapterFacts.Kpi> kpis = List.of(
                kpi("MEASURES", "已登记措施", BigDecimal.valueOf(measureRows.size()), UNIT_ITEM, null,
                        UNIT_ITEM, "按措施编号去重，按状态计数"),
                kpi("CLUES", "待核实线索", BigDecimal.valueOf(issues.size()), UNIT_ITEM, null, UNIT_ITEM,
                        "不与措施数量相加"));
        ChapterFacts.Table measureTable = new ChapterFacts.Table("已登记措施与承诺",
                List.of("行动编号", "事项", "责任人", "截止日", "状态", "验证要求"), measureRows,
                measureRows.isEmpty() ? "未登记措施" : "");
        ChapterFacts.Table issueTable = new ChapterFacts.Table("本部门待核实问题与建议",
                List.of("问题与对象", "观察值", "原因假设", "建议核查", "候选协同"), issueRows,
                issueRows.isEmpty() ? "本期规则未命中" : "");
        String conclusion = "结论已登记措施 " + measureRows.size() + " 项；待核实线索 " + issues.size()
                + " 条。已承诺、已完成和已验收分开，未确认收益不计实绩。";
        ChapterFacts page = new ChapterFacts(kpis, List.of(), List.of(),
                List.of(measureTable, issueTable), issues, List.of(), List.of(), sources(ctx, SHEET_MEASURE));

        List<List<String>> supportRows = List.of();
        ChapterFacts.Kpi supportKpi = kpi("SUPPORT", "待确认支持请求", null, UNIT_ITEM, null,
                UNIT_ITEM, "尚无炮火需求业务台账，不能由规则建议推导支持请求");
        ChapterFacts.Table supportTable = new ChapterFacts.Table("待确认的支持请求",
                List.of("事项", "行动编号", "资源请求"), supportRows,
                "尚无已登记的炮火需求");
        ChapterFacts.Table conditionTable = new ChapterFacts.Table("需要共同核实的条件",
                List.of("协同事项", "验证要求"), List.of(), "尚无已登记的炮火需求");
        String supportConclusion = "暂无已登记的炮火需求。";
        ChapterFacts supportPage = new ChapterFacts(List.of(supportKpi), List.of(), List.of(),
                List.of(supportTable, conditionTable), issues, List.of(), List.of(),
                sources(ctx, "规则扫描"));

        List<Map<String, String>> recompute = ctx.reader().rows(SHEET_FORECAST, ctx.period());
        List<ChapterFacts.Kpi> forecastKpis = new ArrayList<>();
        List<ChapterFacts.Series> forecastSeries = new ArrayList<>();
        List<List<String>> focusRows = new ArrayList<>();
        List<List<String>> reliabilityRows = new ArrayList<>();
        List<ChapterFacts.Table> computedTables = new ArrayList<>();
        for (String model : FORECAST_MODELS) {
            Map<String, String> row = modelRow(recompute, model);
            String unit = "OUTPUT".equals(model) ? UNIT_UNIT
                    : "UNIT_COST".equals(model) ? UNIT_PER_UNIT : UNIT_PERCENT;
            BigDecimal value = num(row.get("预测"));
            BigDecimal current = num(row.get("实际"));
            forecastKpis.add(kpi(model, text(row, "名称"), value, unit, null, unit,
                    text(row, "入选方法") + " · " + text(row, "状态")));
            forecastSeries.add(modelSeries(ctx, model, row));
            focusRows.add(List.of(text(row, "名称"), "", format(current), format(value),
                    format(delta(value, current)), text(row, "入选方法") + " · " + text(row, "状态")));
            reliabilityRows.add(List.of(text(row, "名称"), text(row, "依据"),
                    text(row, "连续月数") + "个月", text(row, "回测月数"), text(row, "回测MAE"), "",
                    text(row, "经验下界") + "–" + text(row, "经验上界")));
            computedTables.add(computedTable(ReportComputedViews.historyBasis(ctx.reader(), D06_DEPT,
                    model, ctx.months()), "历史计算依据 · " + text(row, "名称")));
            computedTables.add(computedTable(ReportComputedViews.backtest(ctx.reader(), D06_DEPT,
                    model, ctx.months()), "逐月向前回测 · " + text(row, "名称")));
            computedTables.add(computedTable(ReportComputedViews.candidates(ctx.reader(), D06_DEPT,
                    model), "候选方法比较 · " + text(row, "名称")));
        }
        List<ChapterFacts.Table> tables = new ArrayList<>();
        tables.add(new ChapterFacts.Table("重点指标预测",
                List.of("指标", "下期目标（选填）", "本期实际 / 模拟基线", "下期数据预测", "较本期变化",
                        "方法与依据"), focusRows, focusRows.isEmpty() ? MISSING_REASON : ""));
        tables.add(new ChapterFacts.Table("下期重点工作事项",
                List.of("事项", "负责人", "时间节点", "量化目标", "确认状态"), List.of(),
                "未登记下期重点事项"));
        List<List<String>> compareRows = new ArrayList<>();
        for (ChapterFacts.Issue issue : issues) {
            compareRows.add(List.of(issue.suggestion(), "按证据核实业务条件", "次月指标复核"));
        }
        tables.add(new ChapterFacts.Table("措施比较与验证",
                List.of("可讨论方向", "需验证的业务条件", "效果验证"), compareRows,
                compareRows.isEmpty() ? "本期无可讨论方向" : ""));
        tables.add(new ChapterFacts.Table("预测可靠性与数据口径",
                List.of("指标", "来源与口径", "使用历史", "回测月数", "回测MAE", "回测WAPE", "经验波动范围"),
                reliabilityRows, ""));
        tables.addAll(computedTables);
        String forecastConclusion = "结论下一期重点指标预测按报告月截止月口径匹配下月预测；未来期间不计入本期。";
        ChapterFacts forecastPage = new ChapterFacts(forecastKpis, List.of(), forecastSeries, tables,
                issues, List.of(), List.of(), sources(ctx, SHEET_FORECAST));

        ChapterFacts followupFacts = composer.followup(ctx);
        boolean noPrior = followupFacts.kpis().stream()
                .filter(kpi -> "items".equals(kpi.code())).findFirst()
                .map(kpi -> kpi.value() == null || kpi.value().compareTo(BigDecimal.ZERO) == 0)
                .orElse(true);
        String followupConclusion = noPrior
                ? "结论尚未登记上月改善事项；缺记录不判定完成或有效。"
                : "结论上月及更早事项按登记口径跟踪；执行与效果分别核验，未验证不认定收益。";
        ChapterFacts.PageBlock followupPage = new ChapterFacts.PageBlock("template-followup",
                "上月改善事项与本月效果", followupConclusion, followupFacts);
        return chapter(List.of(
                new ChapterFacts.PageBlock("actions", "问题清单与行动承诺", conclusion, page),
                new ChapterFacts.PageBlock("support", "炮火需求", supportConclusion, supportPage),
                new ChapterFacts.PageBlock("forecast", "下一期重点指标预测", forecastConclusion,
                        forecastPage),
                followupPage), issues, sources(ctx, SHEET_FORECAST));
    }

    private Map<String, String> modelRow(List<Map<String, String>> recompute, String model) {
        for (Map<String, String> row : recompute) {
            String report = row.get("报告");
            if ((D06_DEPT.equals(report) || "dept_D06".equals(report) || "制造部".equals(report))
                    && model.equals(row.get("指标"))) {
                return row;
            }
        }
        return java.util.Collections.emptyMap();
    }

    private ChapterFacts.Series modelSeries(ReportChapterComposer.Context ctx, String model,
                                            Map<String, String> row) {
        List<String> labels = new ArrayList<>(ctx.months());
        labels.add(YearMonth.parse(ctx.period()).plusMonths(1).toString() + " 预测");
        Map<String, BigDecimal> historyByMonth = new LinkedHashMap<>();
        for (String month : ctx.months()) {
            for (Map<String, String> basis : ctx.reader().rows(SHEET_ACTUAL_BASIS, month)) {
                if (D06_DEPT.equals(basis.get("部门")) && model.equals(basis.get("指标"))) {
                    historyByMonth.put(month, num(basis.get("实际")));
                }
            }
        }
        List<BigDecimal> history = new ArrayList<>();
        List<BigDecimal> forecast = new ArrayList<>();
        List<BigDecimal> lower = new ArrayList<>();
        List<BigDecimal> upper = new ArrayList<>();
        List<String> months = ctx.months();
        for (int i = 0; i < months.size(); i++) {
            BigDecimal value = historyByMonth.get(months.get(i));
            history.add(value);
            forecast.add(i == months.size() - 1 ? value : null);
            lower.add(null);
            upper.add(null);
        }
        history.add(null);
        forecast.add(num(row.get("预测")));
        lower.add(num(row.get("经验下界")));
        upper.add(num(row.get("经验上界")));
        String unit = "OUTPUT".equals(model) ? UNIT_UNIT
                : "UNIT_COST".equals(model) ? UNIT_PER_UNIT : UNIT_PERCENT;
        return new ChapterFacts.Series(text(row, "名称") + " · 下期数据预测", unit, labels,
                List.of(new ChapterFacts.NamedSeries("历史", history),
                        new ChapterFacts.NamedSeries("预测", forecast),
                        new ChapterFacts.NamedSeries("经验下界", lower),
                        new ChapterFacts.NamedSeries("经验上界", upper)),
                "computed:backtest:" + model, "line");
    }


    private static final Map<String, String> CHART_TYPES = Map.ofEntries(
            Map.entry("制造域管理毛利趋势", "line"),
            Map.entry("产品制造成本", "columns"),
            Map.entry("主要对象对指标环比变化的贡献", "delta"),
            Map.entry("各产线计划与实际入库", "pair"),
            Map.entry("各产线入库达成率", "bars"),
            Map.entry("产线换模总时间", "stack"),
            Map.entry("订单延期天数", "bars"),
            Map.entry("交付状态对应订单数量", "stack"),
            Map.entry("试产转量产周期：实际与计划", "pair"),
            Map.entry("制造域管理毛利同比桥", "waterfall"),
            Map.entry("单台成本变化：同产品与结构", "delta"),
            Map.entry("单台材料同比因素桥", "waterfall"),
            Map.entry("签收口径产品单台材料", "bars"),
            Map.entry("材料降本方式单台节约", "stack"),
            Map.entry("单台人工同比因素桥", "waterfall"),
            Map.entry("单台电费六个月趋势", "line"),
            Map.entry("水电气能耗结构", "ring"),
            Map.entry("各类降本年度目标与累计验证效益", "pair"),
            Map.entry("质量成本四分类", "ring"),
            Map.entry("OEE 六大损失", "bars"),
            Map.entry("分产线 OEE", "rank"),
            Map.entry("异常工时结构", "stack"),
            Map.entry("异常工单类型", "columns"),
            Map.entry("完整补充批次库龄结构", "stack")
    );

    private ChapterFacts typed(ChapterFacts facts) {
        List<ChapterFacts.Series> series = new ArrayList<>();
        for (ChapterFacts.Series s : facts.series()) {
            String type = CHART_TYPES.getOrDefault(s.title(), s.chartType());
            series.add(new ChapterFacts.Series(s.title(), s.unit(), s.labels(), s.series(),
                    s.drillSheet(), type));
        }
        return new ChapterFacts(facts.kpis(), facts.ribbon(), series, facts.tables(), facts.issues(),
                facts.forecasts(), facts.cashWeeks(), facts.sources(), facts.pages());
    }

    // ===== helpers =====

    private ChapterFacts chapter(List<ChapterFacts.PageBlock> pages, List<ChapterFacts.Issue> issues,
                                 List<String> sources) {
        List<ChapterFacts.PageBlock> typedPages = new ArrayList<>();
        for (ChapterFacts.PageBlock page : pages) {
            typedPages.add(new ChapterFacts.PageBlock(page.pageKey(), page.title(), page.conclusion(),
                    typed(page.facts())));
        }
        List<ChapterFacts.Kpi> kpis = typedPages.isEmpty() ? List.of()
                : typedPages.getFirst().facts().kpis();
        return new ChapterFacts(kpis, List.of(), List.of(), List.of(), issues, List.of(), List.of(),
                sources, typedPages);
    }

    private ChapterFacts.Table coreTargetTable(List<ChapterFacts.Kpi> kpis) {
        List<List<String>> rows = new ArrayList<>();
        for (ChapterFacts.Kpi kpi : kpis) {
            BigDecimal prior = kpi.delta() == null || kpi.value() == null ? null
                    : kpi.value().subtract(kpi.delta());
            rows.add(List.of(kpi.label(), kpi.unit(), format(kpi.value()), format(prior),
                    format(kpi.delta()), "", "未设", ""));
        }
        return new ChapterFacts.Table("核心指标与已登记目标",
                List.of("指标", "单位", "实际", "上月", "环比差异", "复核目标", "目标状态", "目标版本"),
                rows, "无已复核目标，不据模拟目标考核");
    }

    private ChapterFacts.Table computedTable(List<Map<String, String>> rows, String title) {
        List<String> columns = rows.isEmpty() ? List.of() : List.copyOf(rows.getFirst().keySet());
        List<List<String>> tableRows = new ArrayList<>();
        for (Map<String, String> row : rows) {
            List<String> cells = new ArrayList<>();
            for (String column : columns) cells.add(row.getOrDefault(column, ""));
            tableRows.add(cells);
        }
        return new ChapterFacts.Table(title, columns, tableRows, tableRows.isEmpty() ? MISSING_REASON : "");
    }

    private ChapterFacts.Series monthSeries(ReportChapterComposer.Context ctx, String title, String unit,
                                            Function<String, BigDecimal> fn, String drill) {
        List<String> labels = ctx.months();
        List<BigDecimal> values = new ArrayList<>();
        for (String month : labels) values.add(fn.apply(month));
        return new ChapterFacts.Series(title, unit, labels,
                List.of(new ChapterFacts.NamedSeries(title, values)), drill);
    }

    private List<ChapterFacts.Issue> issuesFor(List<ChapterFacts.Issue> issues, List<String> owners) {
        return issues.stream()
                .filter(issue -> issue.owners().stream().anyMatch(owners::contains))
                .toList();
    }

    private Map<String, BigDecimal> wideRow(ReportChapterComposer.Context ctx, String month) {
        Map<String, BigDecimal> metrics = new LinkedHashMap<>();
        ctx.metrics().forEach((code, metric) -> metrics.put(code, metric.value()));
        return ReportComputedViews.wideRow(ctx.reader(), metrics, month);
    }

    private BigDecimal metric(ReportChapterComposer.Context ctx, String code) {
        ReportChapterComposer.FrozenMetric metric = ctx.metrics().get(code);
        return metric == null ? null : metric.value();
    }

    private Map<String, BigDecimal> groupValues(ReportChapterComposer.Context ctx, String sheet,
                                                String groupField, String valueField, String month) {
        Map<String, BigDecimal> values = new LinkedHashMap<>();
        for (ReportChapterComposer.Group group : ctx.reader().groupSum(sheet, groupField, valueField,
                month)) {
            values.put(group.name(), group.value());
        }
        return values;
    }

    private List<String> sources(ReportChapterComposer.Context ctx, String sheet) {
        List<String> sources = new ArrayList<>();
        sources.add("月度数据版本 " + ctx.period());
        if (sheet != null) sources.add(sheet);
        return sources;
    }

    private ChapterFacts.Kpi kpi(String code, String label, BigDecimal value, String unit,
                                 BigDecimal delta, String deltaUnit, String formula) {
        return new ChapterFacts.Kpi(code, label, value, unit, delta, deltaUnit,
                value == null ? STATUS_MISSING : STATUS_COMPUTED,
                value == null ? MISSING_REASON : null, formula);
    }

    private BigDecimal sumField(List<Map<String, String>> rows, String field) {
        BigDecimal total = BigDecimal.ZERO;
        boolean found = false;
        for (Map<String, String> row : rows) {
            BigDecimal value = num(row.get(field));
            if (value != null) {
                total = total.add(value);
                found = true;
            }
        }
        return found ? total : null;
    }

    private String text(Map<String, String> row, String key) {
        String value = row.get(key);
        return value == null ? "" : value;
    }

    private BigDecimal num(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private BigDecimal wan(BigDecimal value) {
        return value == null ? null : value.divide(WAN, 2, RoundingMode.HALF_UP);
    }

    private BigDecimal percent(BigDecimal ratio) {
        return ratio == null ? null : ratio.multiply(HUNDRED).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal ratio(BigDecimal numerator, BigDecimal denominator) {
        if (numerator == null || denominator == null
                || denominator.compareTo(BigDecimal.ZERO) == 0) {
            return null;
        }
        return numerator.divide(denominator, 10, RoundingMode.HALF_UP);
    }

    private BigDecimal delta(BigDecimal current, BigDecimal previous) {
        return current == null || previous == null ? null : current.subtract(previous);
    }

    private BigDecimal add(BigDecimal total, BigDecimal value) {
        return value == null ? total : total.add(value);
    }

    private BigDecimal multiply(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? null : a.multiply(b);
    }

    private BigDecimal abs(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value.abs();
    }

    private int compareDesc(BigDecimal a, BigDecimal b) {
        return (b == null ? BigDecimal.ZERO : b).compareTo(a == null ? BigDecimal.ZERO : a);
    }

    private String format(BigDecimal value) {
        return value == null ? "" : value.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
                .toPlainString();
    }

    private BigDecimal round2(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal round4(BigDecimal value) {
        return value == null ? null : value.setScale(4, RoundingMode.HALF_UP);
    }

    private String previousMonth(String period) {
        return YearMonth.parse(period).minusMonths(1).toString();
    }
}
