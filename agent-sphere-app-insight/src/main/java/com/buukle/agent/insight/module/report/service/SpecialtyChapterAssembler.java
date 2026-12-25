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
 * Assembles the specialty chapter layouts (sales D01, manufacturing D06, sector boards).
 * Each chapter stacks its pages; every page keeps the shared micro-block skeleton
 * (conclusion, KPI cards, charts with drill sources, tables, rule clues and caliber notes).
 * All values are recomputed from frozen facts; missing inputs stay null (ADR 0003/0005).
 */
class SpecialtyChapterAssembler {

    private static final BigDecimal WAN = new BigDecimal("10000");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final String STATUS_COMPUTED = "COMPUTED";
    private static final String STATUS_MISSING = "MISSING_INPUT";
    private static final String MISSING_REASON = "待取数";
    private static final String UNIT_WAN = "万元";
    private static final String UNIT_PERCENT = "%";
    private static final String UNIT_YUAN = "元";
    private static final String UNIT_DAY = "天";
    private static final String UNIT_PP = "个百分点";
    private static final String SHEET_CONTRIBUTION = "订单贡献核算";
    private static final String SHEET_BUDGET_BRIDGE = "产品销售预算桥";
    private static final String SHEET_SALES_BUDGET = "销售预算";
    private static final String SHEET_WORKING_CAPITAL = "营运资金指标";
    private static final String SHEET_RECEIVABLE = "月末应收账龄";
    private static final String SHEET_GAP_SIM = "收入缺口模拟归因";
    private static final String SHEET_LIFECYCLE = "客户生命周期";
    private static final String SHEET_COLLECTION_SIM = "回款承诺模拟";
    private static final String SHEET_SELLING_EXPENSE = "销售费用归集";
    private static final String SHEET_CHANNEL = "渠道归因台账";
    private static final List<String> D01_OWNERS = List.of("D06", "D01");
    private static final String SHEET_INVENTORY_BATCH = "完整库存批次";
    private static final String SHEET_STOCKING_PLAN = "备货计划对照";
    private static final String SHEET_DISPOSAL = "库存处置方案";
    private static final String SHEET_MEASURE = "改善行动跟踪";
    private static final String SHEET_SIM_ITEM = "模拟改善事项";
    private static final String SHEET_FORECAST = "预测模型复算";
    private static final String SHEET_ROLLING = "滚动预测与假设";
    private static final String SHEET_SCENARIO = "三情景假设";
    private static final String D01_DEPT = "D01";

    private final ReportChapterComposer composer;

    SpecialtyChapterAssembler(ReportChapterComposer composer) {
        this.composer = composer;
    }

    /** Specialty component keys implemented so far; the composer routes only these. */
    boolean supports(String componentKey) {
        return switch (componentKey) {
            case "sales-overview", "sales-products", "sales-margin", "sales-expense", "sales-ar",
                    "sales-inventory", "sales-forecast", "sales-plan" -> true;
            default -> false;
        };
    }

    ReportChapterComposer.Composed compose(ReportChapterComposer.Context ctx,
                                           PackManifest.ReportChapter chapter,
                                           List<ChapterFacts.Issue> issues) {
        List<ChapterFacts.Issue> owned = issuesFor(issues, D01_OWNERS);
        ChapterFacts facts = switch (chapter.componentKey()) {
            case "sales-overview" -> salesOverview(ctx, owned);
            case "sales-products" -> salesProducts(ctx, owned);
            case "sales-margin" -> salesMargin(ctx, owned);
            case "sales-expense" -> salesExpense(ctx, owned);
            case "sales-ar" -> salesAr(ctx, owned);
            case "sales-inventory" -> salesInventory(ctx, owned);
            case "sales-forecast" -> salesForecast(ctx, owned);
            case "sales-plan" -> salesPlan(ctx, owned);
            default -> throw new IllegalArgumentException(
                    "unknown specialty component: " + chapter.componentKey());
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

    // ===== D01 chapter 01: overview =====

    private ChapterFacts salesOverview(ReportChapterComposer.Context ctx, List<ChapterFacts.Issue> issues) {
        Map<String, BigDecimal> current = wideRow(ctx, ctx.period());
        Map<String, BigDecimal> previous = wideRow(ctx, previousMonth(ctx.period()));
        BigDecimal revenue = metric(ctx, "REV");
        BigDecimal priorRevenue = previousMetric(ctx, "REV");
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(kpi("REV", "营业收入", wan(revenue), UNIT_WAN, wan(delta(revenue, priorRevenue)),
                UNIT_WAN, "签收收入按订单行汇总"));
        BigDecimal margin = percent(ratio(metric(ctx, "GM"), revenue));
        BigDecimal priorMargin = percent(ratio(previousMetric(ctx, "GM"), priorRevenue));
        kpis.add(kpi("GM_RATE", "毛利率", margin, UNIT_PERCENT, delta(margin, priorMargin), UNIT_PP,
                "订单毛利口径"));
        BigDecimal expenseRate = percent(ratio(current.get("销售费用"), revenue));
        BigDecimal priorExpenseRate = percent(ratio(previous.get("销售费用"), priorRevenue));
        kpis.add(kpi("EXPENSE_RATE", "销售费用率", expenseRate, UNIT_PERCENT,
                delta(expenseRate, priorExpenseRate), UNIT_PP, "模拟补充；模拟费用归集/确认收入"));
        Map<String, String> capital = firstRow(ctx, SHEET_WORKING_CAPITAL, ctx.period());
        Map<String, String> priorCapital = firstRow(ctx, SHEET_WORKING_CAPITAL, previousMonth(ctx.period()));
        BigDecimal collectionRate = round2(num(capital.get("回款达成率")));
        kpis.add(kpi("COLLECTION_RATE", "回款达成率", collectionRate, UNIT_PERCENT,
                delta(collectionRate, round2(num(priorCapital.get("回款达成率")))), UNIT_PP,
                "模拟补充；登记回款/模拟回款预算"));
        kpis.add(kpi("OVERDUE", "逾期账款", wan(current.get("逾期")), UNIT_WAN,
                wan(delta(current.get("逾期"), previous.get("逾期"))), UNIT_WAN, "月末逾期应收余额"));
        BigDecimal inventoryDays = round2(num(capital.get("库存周转天数")));
        kpis.add(kpi("INVENTORY_DAYS", "库存周转天数", inventoryDays, UNIT_DAY,
                delta(inventoryDays, round2(num(priorCapital.get("库存周转天数")))), UNIT_DAY,
                "模拟补充；期初期末平均库存/销售成本×期间天数"));

        List<ChapterFacts.Series> series = new ArrayList<>();
        series.add(monthSeries(ctx, "近六个月收入", UNIT_WAN,
                month -> wan(metric(ctx, "REV", month)), "computed:monthly-basis"));
        series.add(monthSeries(ctx, "同口径销售费用趋势", UNIT_WAN,
                month -> wan(wideRow(ctx, month).get("销售费用")), "computed:monthly-basis"));
        series.add(productContribution(ctx));

        List<ChapterFacts.Table> tables = new ArrayList<>();
        tables.add(coreTargetTable(kpis));
        tables.add(yearBudgetTable(ctx));
        tables.add(boundaryTable());

        String conclusion = "结论销售部：确认净收入 " + format(revenue) + " 元。较上月变化 "
                + format(delta(revenue, priorRevenue)) + " 元。尚无可判定达成的已复核目标，不能据模拟目标考核。"
                + "主要数值变动对象：" + topProduct(ctx) + "；需要继续验证业务原因。"
                + "判断重点：按客户产品分解收入差异；核实丢单、价格与交付节奏。";
        ChapterFacts page = new ChapterFacts(kpis, List.of(), series, tables, issues, List.of(),
                List.of(), sources(ctx, "computed:monthly-basis"));
        return chapter(List.of(new ChapterFacts.PageBlock("sales-overview", "核心指标看板与综合诊断",
                conclusion, page)), issues, sources(ctx, "computed:monthly-basis"));
    }

    // ===== D01 chapter 02: products / gap / customers =====

    private ChapterFacts salesProducts(ReportChapterComposer.Context ctx, List<ChapterFacts.Issue> issues) {
        List<ChapterFacts.PageBlock> pages = new ArrayList<>();
        pages.add(productsPage(ctx, issues));
        pages.add(gapPage(ctx, issues));
        pages.add(customersPage(ctx, issues));
        return chapter(pages, issues, sources(ctx, SHEET_BUDGET_BRIDGE));
    }

    private ChapterFacts.PageBlock productsPage(ReportChapterComposer.Context ctx,
                                                List<ChapterFacts.Issue> issues) {
        List<Map<String, String>> bridge = ctx.reader().rows(SHEET_BUDGET_BRIDGE, ctx.period());
        BigDecimal actual = sumField(bridge, "实际收入");
        BigDecimal budget = sumField(bridge, "预算收入");
        BigDecimal priorYear = sumField(bridge, "同期收入");
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(kpi("REV", "销售收入", wan(actual), UNIT_WAN, null, UNIT_WAN, "按产品汇总实绩"));
        kpis.add(kpi("YOY", "收入同比增速", percent(ratio(delta(actual, priorYear), priorYear)),
                UNIT_PERCENT, null, UNIT_PP, "模拟补充；同期模拟参照"));
        BigDecimal cumulativeActual = BigDecimal.ZERO;
        BigDecimal cumulativeBudget = BigDecimal.ZERO;
        for (String month : ctx.months()) {
            List<Map<String, String>> rows = ctx.reader().rows(SHEET_BUDGET_BRIDGE, month);
            cumulativeActual = add(cumulativeActual, sumField(rows, "实际收入"));
            cumulativeBudget = add(cumulativeBudget, sumField(rows, "预算收入"));
        }
        kpis.add(kpi("CUM_RATE", "累计收入达成率", percent(ratio(cumulativeActual, cumulativeBudget)),
                UNIT_PERCENT, null, UNIT_PP, "模拟补充；累计收入/模拟累计预算"));
        BigDecimal maxGap = BigDecimal.ZERO;
        for (Map<String, String> row : bridge) {
            BigDecimal gap = num(row.get("收入缺口"));
            if (gap != null && gap.compareTo(maxGap) > 0) maxGap = gap;
        }
        kpis.add(kpi("MAX_GAP", "最大产品收入缺口", wan(maxGap), UNIT_WAN, null, UNIT_WAN,
                "预算减实绩取正值，按缺口降序"));

        List<String> labels = new ArrayList<>();
        List<BigDecimal> budgetValues = new ArrayList<>();
        List<BigDecimal> actualValues = new ArrayList<>();
        List<List<String>> rows = new ArrayList<>();
        for (Map<String, String> row : bridge) {
            labels.add(row.get("产品编码"));
            budgetValues.add(wan(num(row.get("预算收入"))));
            actualValues.add(wan(num(row.get("实际收入"))));
            BigDecimal rowActual = num(row.get("实际收入"));
            BigDecimal rowBudget = num(row.get("预算收入"));
            BigDecimal rowPrior = num(row.get("同期收入"));
            rows.add(List.of(row.get("产品编码") + " / " + row.get("产品线"),
                    format(rowActual), format(rowBudget),
                    format(percent(ratio(rowActual, rowBudget))),
                    format(percent(ratio(delta(rowActual, rowPrior), rowPrior))),
                    format(num(row.get("收入缺口")))));
        }
        ChapterFacts.Series chart = new ChapterFacts.Series("产品线收入与预算", UNIT_WAN, labels,
                List.of(new ChapterFacts.NamedSeries("预算", budgetValues),
                        new ChapterFacts.NamedSeries("收入", actualValues)), SHEET_BUDGET_BRIDGE);
        ChapterFacts.Table table = new ChapterFacts.Table("分产品达成情况",
                List.of("产品 / 产品线", "实际收入（元）", "预算收入（元）", "达成率", "同比", "收入缺口（元）"),
                rows, rows.isEmpty() ? MISSING_REASON : "");
        String conclusion = "结论销售收入 " + format(wan(actual)) + " 万元；收入同比增速 "
                + format(percent(ratio(delta(actual, priorYear), priorYear))) + " %；累计收入达成率 "
                + format(percent(ratio(cumulativeActual, cumulativeBudget)))
                + " %。已用关联模拟台账补齐，经营原因与执行效果仍按证据口径区分。";
        ChapterFacts page = new ChapterFacts(kpis, List.of(), List.of(chart),
                List.of(table, yearBudgetTable(ctx)), issues, List.of(), List.of(),
                sources(ctx, SHEET_BUDGET_BRIDGE));
        return new ChapterFacts.PageBlock("sales-products", "月度收入达成与产品线缺口", conclusion, page);
    }

    private ChapterFacts.PageBlock gapPage(ReportChapterComposer.Context ctx,
                                           List<ChapterFacts.Issue> issues) {
        List<Map<String, String>> bridge = ctx.reader().rows(SHEET_BUDGET_BRIDGE, ctx.period());
        BigDecimal positiveGap = BigDecimal.ZERO;
        for (Map<String, String> row : bridge) {
            BigDecimal gap = num(row.get("收入缺口"));
            if (gap != null && gap.compareTo(BigDecimal.ZERO) > 0) positiveGap = positiveGap.add(gap);
        }
        List<Map<String, String>> attributions = ctx.reader().rows(SHEET_GAP_SIM, ctx.period());
        BigDecimal delay = attributionAmount(attributions, "模拟订单延迟");
        BigDecimal competitor = attributionAmount(attributions, "模拟竞品分流");
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(kpi("GAP", "产品收入缺口", wan(positiveGap), UNIT_WAN, null, UNIT_WAN,
                "产品正缺口合计，不与超额抵消"));
        kpis.add(kpi("DELAY", "模拟归因订单延迟金额", wan(delay), UNIT_WAN, null, UNIT_WAN,
                "模拟补充；模拟归因，非真实原因核实"));
        kpis.add(kpi("COMPETITOR", "模拟归因竞品分流金额", wan(competitor), UNIT_WAN, null, UNIT_WAN,
                "模拟补充；模拟归因，非真实竞品证据"));
        kpis.add(kpi("WEAK_REGION", "最弱区域达成率", null, UNIT_PERCENT, null, UNIT_PP,
                "客户区域映射待取数"));

        List<String> labels = new ArrayList<>();
        List<BigDecimal> values = new ArrayList<>();
        for (Map<String, String> row : attributions) {
            labels.add(row.get("原因"));
            values.add(wan(num(row.get("缺口金额"))));
        }
        ChapterFacts.Series chart = new ChapterFacts.Series("收入缺口模拟原因", UNIT_WAN, labels,
                List.of(new ChapterFacts.NamedSeries("缺口金额", values)), SHEET_GAP_SIM);
        ChapterFacts.Table regionTable = new ChapterFacts.Table("分区域达成情况",
                List.of("区域", "实际收入（元）", "预算收入（元）", "达成率", "收入缺口（元）"),
                List.of(), "客户区域映射待取数");
        ChapterFacts.Table followTable = new ChapterFacts.Table("大客户订单跟进",
                List.of("客户编码", "产品编码", "实际收入（元）", "预算收入（元）", "达成率", "收入缺口（元）", "基准"),
                bridge.stream().map(row -> List.of(text(row, "客户编码"), text(row, "产品编码"),
                        text(row, "实际收入"), text(row, "预算收入"),
                        format(percent(ratio(num(row.get("实际收入")), num(row.get("预算收入"))))),
                        text(row, "收入缺口"), text(row, "基准"))).toList(),
                bridge.isEmpty() ? MISSING_REASON : "");
        String conclusion = "结论产品正缺口合计 " + format(wan(positiveGap))
                + " 万元；模拟归因订单延迟 " + format(wan(delay)) + " 万元、竞品分流 "
                + format(wan(competitor)) + " 万元。模拟归因非真实原因认定，需按证据核实。";
        ChapterFacts page = new ChapterFacts(kpis, List.of(), List.of(chart),
                List.of(regionTable, followTable), issues, List.of(), List.of(),
                sources(ctx, SHEET_GAP_SIM));
        return new ChapterFacts.PageBlock("sales-gap", "产品线缺口下钻", conclusion, page);
    }

    private ChapterFacts.PageBlock customersPage(ReportChapterComposer.Context ctx,
                                                 List<ChapterFacts.Issue> issues) {
        List<Map<String, String>> lifecycle = ctx.reader().rows(SHEET_LIFECYCLE, ctx.period());
        List<Map<String, String>> sorted = new ArrayList<>(lifecycle);
        sorted.sort((a, b) -> compareDesc(num(a.get("本月收入")), num(b.get("本月收入"))));
        BigDecimal total = sumField(lifecycle, "本月收入");
        BigDecimal top5 = BigDecimal.ZERO;
        for (int i = 0; i < Math.min(5, sorted.size()); i++) {
            BigDecimal value = num(sorted.get(i).get("本月收入"));
            if (value != null) top5 = top5.add(value);
        }
        long newCustomers = lifecycle.stream()
                .filter(row -> "1".equals(row.get("本年新签"))).count();
        long repurchase = lifecycle.stream()
                .filter(row -> "1".equals(row.get("本月复购"))).count();
        BigDecimal repurchaseRate = lifecycle.isEmpty() ? BigDecimal.ZERO
                : percent(ratio(BigDecimal.valueOf(repurchase), BigDecimal.valueOf(lifecycle.size())));
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(kpi("TOP5_RATE", "TOP5 客户收入占比", percent(ratio(top5, total)), UNIT_PERCENT,
                null, UNIT_PP, "前五户收入之和÷总收入"));
        kpis.add(kpi("TOP5_REV", "TOP5 客户收入", wan(top5), UNIT_WAN, null, UNIT_WAN,
                "按客户合计收入降序取前五"));
        kpis.add(kpi("NEW", "年内新签客户", BigDecimal.valueOf(newCustomers), "家", null, "家",
                "模拟补充；按已观察历史最早成交日期"));
        kpis.add(kpi("REPURCHASE", "老客户复购率", repurchaseRate, UNIT_PERCENT, null, UNIT_PP,
                "模拟补充；存量客户中本月再次成交的比例"));

        List<String> labels = new ArrayList<>();
        List<BigDecimal> values = new ArrayList<>();
        for (int i = 0; i < Math.min(5, sorted.size()); i++) {
            labels.add(sorted.get(i).get("客户编码"));
            values.add(wan(num(sorted.get(i).get("本月收入"))));
        }
        ChapterFacts.Series chart = new ChapterFacts.Series("客户收入集中度", UNIT_WAN, labels,
                List.of(new ChapterFacts.NamedSeries("本月收入", values)), SHEET_LIFECYCLE);
        ChapterFacts.Table table = new ChapterFacts.Table("客户结构健康度",
                List.of("客户编码", "本月收入（元）", "首次成交日期", "本年新签", "本月复购"),
                sorted.stream().map(row -> List.of(text(row, "客户编码"), text(row, "本月收入"),
                        text(row, "首次成交日期"), text(row, "本年新签"), text(row, "本月复购"))).toList(),
                sorted.isEmpty() ? MISSING_REASON : "");
        String conclusion = "结论 TOP5 客户收入占比 " + format(percent(ratio(top5, total)))
                + " %；年内新签客户 " + newCustomers + " 家；老客户复购率 " + format(repurchaseRate)
                + " %。新签与复购按模拟观察窗口口径，需结合完整历史核实。";
        ChapterFacts page = new ChapterFacts(kpis, List.of(), List.of(chart), List.of(table), issues,
                List.of(), List.of(), sources(ctx, SHEET_LIFECYCLE));
        return new ChapterFacts.PageBlock("sales-customers", "客户集中度与新签动能", conclusion, page);
    }


    // ===== D01 chapter 03: margin / margin-bridge =====

    private ChapterFacts salesMargin(ReportChapterComposer.Context ctx, List<ChapterFacts.Issue> issues) {
        List<Map<String, String>> bridge = ctx.reader().rows(SHEET_BUDGET_BRIDGE, ctx.period());
        BigDecimal gross = metric(ctx, "GM");
        BigDecimal revenue = metric(ctx, "REV");
        BigDecimal actualGross = sumField(bridge, "实际毛利");
        BigDecimal budgetGross = sumField(bridge, "预算毛利");
        BigDecimal budgetRevenue = sumField(bridge, "预算收入");
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(kpi("GM", "毛利额", wan(gross), UNIT_WAN,
                wan(delta(gross, previousMetric(ctx, "GM"))), UNIT_WAN, "毛利 = 净收入 − 销售成本"));
        kpis.add(kpi("GM_RATE", "毛利率", percent(ratio(gross, revenue)), UNIT_PERCENT, null, UNIT_PP,
                "汇总毛利÷汇总净收入"));
        kpis.add(kpi("GM_YOY", "毛利额同比", null, UNIT_PERCENT, null, UNIT_PP,
                "同期模拟毛利待取数"));
        List<ChapterFacts.Series> series = new ArrayList<>();
        series.add(monthSeries(ctx, "月度毛利额", UNIT_WAN, month -> wan(metric(ctx, "GM", month)),
                "computed:monthly-basis"));
        series.add(productLineMargin(ctx, bridge));
        ChapterFacts page = new ChapterFacts(kpis, List.of(), series, List.of(yearBudgetTable(ctx)),
                issues, List.of(), List.of(), sources(ctx, SHEET_BUDGET_BRIDGE));
        String conclusion = "结论毛利额 " + format(wan(gross)) + " 万元；毛利率 "
                + format(percent(ratio(gross, revenue))) + " %。已用关联模拟台账补齐，"
                + "经营原因与执行效果仍按证据口径区分。";

        BigDecimal quantity = sumField(bridge, "数量影响");
        BigDecimal price = sumField(bridge, "价格影响");
        BigDecimal cost = sumField(bridge, "成本影响");
        List<ChapterFacts.Kpi> bridgeKpis = new ArrayList<>();
        bridgeKpis.add(kpi("GM_BUDGET_DIFF", "毛利额预算差异", wan(delta(actualGross, budgetGross)),
                UNIT_WAN, null, UNIT_WAN, "实际毛利−预算毛利"));
        BigDecimal actualRate = percent(ratio(actualGross, sumField(bridge, "实际收入")));
        BigDecimal budgetRate = percent(ratio(budgetGross, budgetRevenue));
        bridgeKpis.add(kpi("GM_RATE_DIFF", "毛利率预算差异", delta(actualRate, budgetRate), UNIT_PP,
                null, UNIT_PP, "实际率减预算率为百分点差"));
        bridgeKpis.add(kpi("GM_YOY_DIFF", "毛利额同比差异", null, UNIT_WAN, null, UNIT_WAN,
                "同期模拟毛利待取数"));
        ChapterFacts.Series waterfall = new ChapterFacts.Series("毛利预算差异：数量、价格、成本", UNIT_WAN,
                List.of("预算毛利", "数量影响", "价格影响", "成本影响", "实际毛利"),
                List.of(new ChapterFacts.NamedSeries("毛利 / 影响",
                        java.util.Arrays.asList(wan(budgetGross), wan(quantity), wan(price), wan(cost),
                                wan(actualGross)))),
                SHEET_BUDGET_BRIDGE);
        BigDecimal totalImpact = add(add(abs(quantity), abs(price)), abs(cost));
        List<List<String>> attributionRows = new ArrayList<>();
        BigDecimal[] impacts = {quantity, price, cost};
        String[] names = {"数量影响", "价格影响", "成本影响"};
        for (int i = 0; i < names.length; i++) {
            attributionRows.add(List.of(names[i], format(percent(ratio(impacts[i], revenue))),
                    format(percent(ratio(impacts[i], totalImpact))), format(impacts[i]), "模拟底稿"));
        }
        ChapterFacts.Table attribution = new ChapterFacts.Table("毛利率缺口归因",
                List.of("归因项", "影响百分点", "占缺口", "对应毛利额（元）", "证据状态"),
                attributionRows, "");
        ChapterFacts bridgePage = new ChapterFacts(bridgeKpis, List.of(), List.of(waterfall),
                List.of(attribution), issues, List.of(), List.of(), sources(ctx, SHEET_BUDGET_BRIDGE));
        String bridgeConclusion = "结论毛利额预算差异 " + format(wan(delta(actualGross, budgetGross)))
                + " 万元；毛利率预算差异 " + format(delta(actualRate, budgetRate)) + " 个百分点。";
        return chapter(List.of(
                new ChapterFacts.PageBlock("sales-margin", "毛利率表现与缺口归因", conclusion, page),
                new ChapterFacts.PageBlock("sales-margin-bridge", "毛利差异分解", bridgeConclusion,
                        bridgePage)), issues, sources(ctx, SHEET_BUDGET_BRIDGE));
    }

    private ChapterFacts.Series productLineMargin(ReportChapterComposer.Context ctx,
                                                  List<Map<String, String>> bridge) {
        Map<String, BigDecimal> grossByLine = new LinkedHashMap<>();
        Map<String, BigDecimal> revenueByLine = new LinkedHashMap<>();
        for (Map<String, String> row : bridge) {
            String line = row.get("产品线");
            grossByLine.merge(line, num(row.get("实际毛利")) == null ? BigDecimal.ZERO
                    : num(row.get("实际毛利")), BigDecimal::add);
            revenueByLine.merge(line, num(row.get("实际收入")) == null ? BigDecimal.ZERO
                    : num(row.get("实际收入")), BigDecimal::add);
        }
        List<String> labels = new ArrayList<>(grossByLine.keySet());
        List<BigDecimal> values = new ArrayList<>();
        for (String line : labels) {
            values.add(percent(ratio(grossByLine.get(line), revenueByLine.get(line))));
        }
        return new ChapterFacts.Series("产品线毛利率", UNIT_PERCENT, labels,
                List.of(new ChapterFacts.NamedSeries("实际毛利率", values)), SHEET_BUDGET_BRIDGE);
    }

    // ===== D01 chapter 04: expense / roi =====

    private ChapterFacts salesExpense(ReportChapterComposer.Context ctx, List<ChapterFacts.Issue> issues) {
        List<Map<String, String>> expenses = ctx.reader().rows(SHEET_SELLING_EXPENSE, ctx.period());
        BigDecimal actual = sumField(expenses, "实际");
        BigDecimal priorYear = sumField(expenses, "同期");
        BigDecimal revenue = metric(ctx, "REV");
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(kpi("EXPENSE", "销售费用总额", actual, UNIT_YUAN, null, UNIT_YUAN, "模拟费用归集合计"));
        kpis.add(kpi("EXPENSE_RATE", "销售费用率", percent(ratio(actual, revenue)), UNIT_PERCENT,
                null, UNIT_PP, "模拟费用归集/确认收入"));
        kpis.add(kpi("EXPENSE_YOY", "费用总额同比", percent(ratio(delta(actual, priorYear), priorYear)),
                UNIT_PERCENT, null, UNIT_PP, "模拟补充；同期模拟参照"));
        List<String> labels = new ArrayList<>();
        List<BigDecimal> budgetValues = new ArrayList<>();
        List<BigDecimal> actualValues = new ArrayList<>();
        List<List<String>> rows = new ArrayList<>();
        for (Map<String, String> row : expenses) {
            labels.add(row.get("费用项目"));
            budgetValues.add(num(row.get("预算")));
            actualValues.add(num(row.get("实际")));
            BigDecimal rowActual = num(row.get("实际"));
            BigDecimal rowPrior = num(row.get("同期"));
            rows.add(List.of(text(row, "费用项目"), text(row, "实际"), text(row, "预算"),
                    format(delta(rowActual, num(row.get("预算")))), text(row, "同期"),
                    format(percent(ratio(delta(rowActual, rowPrior), rowPrior)))));
        }
        ChapterFacts.Series pair = new ChapterFacts.Series("销售费用实际与模拟预算", UNIT_YUAN, labels,
                List.of(new ChapterFacts.NamedSeries("预算", budgetValues),
                        new ChapterFacts.NamedSeries("实际", actualValues)), SHEET_SELLING_EXPENSE);
        ChapterFacts.Series trend = monthSeries(ctx, "完整归集销售费用趋势", UNIT_WAN,
                month -> wan(wideRow(ctx, month).get("销售费用")), "computed:monthly-basis");
        ChapterFacts.Table table = new ChapterFacts.Table("完整销售费用分项",
                List.of("费用项目", "实际（元）", "预算（元）", "差异（元）", "同期（元）", "同比"), rows,
                rows.isEmpty() ? MISSING_REASON : "");
        String conclusion = "结论销售费用总额 " + format(actual) + " 元；销售费用率 "
                + format(percent(ratio(actual, revenue))) + " %；费用总额同比 "
                + format(percent(ratio(delta(actual, priorYear), priorYear))) + " %。";
        ChapterFacts page = new ChapterFacts(kpis, List.of(), List.of(pair, trend),
                List.of(table, yearBudgetTable(ctx)), issues, List.of(), List.of(),
                sources(ctx, SHEET_SELLING_EXPENSE));

        List<Map<String, String>> channels = ctx.reader().rows(SHEET_CHANNEL, ctx.period());
        BigDecimal investment = sumField(channels, "投入");
        long belowRedline = channels.stream().filter(row -> {
            BigDecimal roi = num(row.get("ROI"));
            BigDecimal redline = num(row.get("模拟红线"));
            return roi != null && redline != null && roi.compareTo(redline) < 0;
        }).count();
        BigDecimal bestRoi = null;
        for (Map<String, String> row : channels) {
            BigDecimal roi = num(row.get("ROI"));
            if (roi != null && (bestRoi == null || roi.compareTo(bestRoi) > 0)) bestRoi = roi;
        }
        List<ChapterFacts.Kpi> roiKpis = new ArrayList<>();
        roiKpis.add(kpi("AD_COST", "推广费总额", wan(investment), UNIT_WAN, null, UNIT_WAN,
                "渠道归因台账投入合计"));
        roiKpis.add(kpi("BELOW_REDLINE", "低于红线渠道", BigDecimal.valueOf(belowRedline), "个",
                null, "个", "ROI 低于模拟红线"));
        roiKpis.add(kpi("BEST_ROI", "最优渠道 ROI", bestRoi, "倍", null, "倍", "渠道投入产出比最大值"));
        List<String> channelLabels = new ArrayList<>();
        List<BigDecimal> investValues = new ArrayList<>();
        List<BigDecimal> contractValues = new ArrayList<>();
        List<BigDecimal> roiValues = new ArrayList<>();
        List<List<String>> channelRows = new ArrayList<>();
        for (Map<String, String> row : channels) {
            channelLabels.add(row.get("渠道"));
            investValues.add(wan(num(row.get("投入"))));
            contractValues.add(wan(num(row.get("归因新签合同"))));
            roiValues.add(num(row.get("ROI")));
            BigDecimal roi = num(row.get("ROI"));
            BigDecimal redline = num(row.get("模拟红线"));
            channelRows.add(List.of(text(row, "渠道"), text(row, "投入"), text(row, "归因新签合同"),
                    format(roi), format(redline), format(delta(roi, redline)),
                    roi != null && redline != null && roi.compareTo(redline) < 0
                            ? "模拟压缩低效投放" : "维持并复核归因"));
        }
        ChapterFacts.Series returns = new ChapterFacts.Series("渠道投入与归因新签合同", UNIT_WAN,
                channelLabels, List.of(new ChapterFacts.NamedSeries("投入", investValues),
                        new ChapterFacts.NamedSeries("模拟归因合同", contractValues)), SHEET_CHANNEL);
        ChapterFacts.Series roiBars = new ChapterFacts.Series("渠道投入产出比", "倍", channelLabels,
                List.of(new ChapterFacts.NamedSeries("ROI", roiValues)), SHEET_CHANNEL);
        ChapterFacts.Table diagnosis = new ChapterFacts.Table("渠道投入产出诊断",
                List.of("渠道", "推广投入（元）", "归因新签合同（元）", "投入产出比", "批准红线", "差异", "处置建议"),
                channelRows, channelRows.isEmpty() ? MISSING_REASON : "");
        String roiConclusion = "结论推广费总额 " + format(wan(investment)) + " 万元；低于红线渠道 "
                + belowRedline + " 个；最优渠道 ROI " + format(bestRoi) + " 倍。";
        ChapterFacts roiPage = new ChapterFacts(roiKpis, List.of(), List.of(returns, roiBars),
                List.of(diagnosis), issues, List.of(), List.of(), sources(ctx, SHEET_CHANNEL));
        return chapter(List.of(
                new ChapterFacts.PageBlock("sales-expense", "费用总览与费率走势", conclusion, page),
                new ChapterFacts.PageBlock("sales-roi", "分渠道投放 ROI 下钻", roiConclusion, roiPage)),
                issues, sources(ctx, SHEET_SELLING_EXPENSE));
    }

    // ===== D01 chapter 05: collections and aging =====

    private ChapterFacts salesAr(ReportChapterComposer.Context ctx, List<ChapterFacts.Issue> issues) {
        Map<String, String> capital = firstRow(ctx, SHEET_WORKING_CAPITAL, ctx.period());
        BigDecimal collection = num(capital.get("本月回款"));
        BigDecimal receivable = num(capital.get("期末应收"));
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(kpi("COLLECTION", "本月回款", wan(collection), UNIT_WAN, null, UNIT_WAN,
                "营运资金指标本月回款"));
        kpis.add(kpi("COLLECTION_YOY", "回款同比", null, UNIT_PERCENT, null, UNIT_PP,
                "同期回款待取数"));
        kpis.add(kpi("AR_BALANCE", "应收账款余额", wan(receivable), UNIT_WAN, null, UNIT_WAN,
                "营运资金指标期末应收"));
        ChapterFacts.Series trend = monthSeries(ctx, "月度回款", UNIT_WAN,
                month -> wan(num(firstRow(ctx, SHEET_WORKING_CAPITAL, month).get("本月回款"))),
                SHEET_WORKING_CAPITAL);
        List<Map<String, String>> aging = ctx.reader().rows(SHEET_RECEIVABLE, ctx.period());
        List<String> arLabels = new ArrayList<>();
        List<BigDecimal> arValues = new ArrayList<>();
        Map<String, BigDecimal> overdueByCustomer = new LinkedHashMap<>();
        Map<String, Integer> maxDaysByCustomer = new LinkedHashMap<>();
        BigDecimal totalOverdue = BigDecimal.ZERO;
        for (Map<String, String> row : aging) {
            BigDecimal overdue = num(row.get("逾期余额_元"));
            if (overdue == null || overdue.compareTo(BigDecimal.ZERO) <= 0) continue;
            arLabels.add(row.get("应收记录编码"));
            arValues.add(wan(overdue));
            String customer = row.get("客户编码");
            overdueByCustomer.merge(customer, overdue, BigDecimal::add);
            Integer days = num(row.get("逾期天数")) == null ? 0 : num(row.get("逾期天数")).intValue();
            maxDaysByCustomer.merge(customer, days, Math::max);
            totalOverdue = totalOverdue.add(overdue);
        }
        ChapterFacts.Series arBars = new ChapterFacts.Series("逾期应收与模拟承诺", UNIT_WAN, arLabels,
                List.of(new ChapterFacts.NamedSeries("逾期余额", arValues)), SHEET_RECEIVABLE);
        Map<String, BigDecimal> commitmentByCustomer = new LinkedHashMap<>();
        for (Map<String, String> row : ctx.reader().rows(SHEET_COLLECTION_SIM, ctx.period())) {
            String customer = row.get("客户编码");
            BigDecimal amount = num(row.get("承诺金额"));
            if (customer != null && amount != null) {
                commitmentByCustomer.merge(customer, amount, BigDecimal::add);
            }
        }
        List<List<String>> customerRows = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> entry : overdueByCustomer.entrySet()) {
            customerRows.add(List.of(entry.getKey(), format(entry.getValue()),
                    String.valueOf(maxDaysByCustomer.getOrDefault(entry.getKey(), 0)),
                    format(percent(ratio(entry.getValue(), totalOverdue))),
                    format(commitmentByCustomer.get(entry.getKey())), "核实催收承诺与到账"));
        }
        ChapterFacts.Table customers = new ChapterFacts.Table("重点逾期客户",
                List.of("客户", "逾期金额（元）", "最大逾期天数", "占逾期比", "已确认催收承诺", "处理建议"),
                customerRows, customerRows.isEmpty() ? "本期无逾期客户" : "");
        String conclusion = "结论本月回款 " + format(wan(collection)) + " 万元；应收账款余额 "
                + format(wan(receivable)) + " 万元。已用关联模拟台账补齐，经营原因与执行效果仍按证据口径区分。";
        ChapterFacts page = new ChapterFacts(kpis, List.of(), List.of(trend, arBars),
                List.of(customers, yearBudgetTable(ctx)), issues, List.of(), List.of(),
                sources(ctx, SHEET_RECEIVABLE));
        return chapter(List.of(new ChapterFacts.PageBlock("sales-ar", "回款达成与账龄结构", conclusion,
                page)), issues, sources(ctx, SHEET_RECEIVABLE));
    }

    // ===== D01 chapter 06: inventory / slow stock =====

    private ChapterFacts salesInventory(ReportChapterComposer.Context ctx, List<ChapterFacts.Issue> issues) {
        Map<String, String> capital = firstRow(ctx, SHEET_WORKING_CAPITAL, ctx.period());
        BigDecimal inventory = wideRow(ctx, ctx.period()).get("库存");
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(kpi("INVENTORY", "期末库存余额", wan(inventory), UNIT_WAN, null, UNIT_WAN,
                "月末库存快照结存金额合计"));
        kpis.add(kpi("INVENTORY_DAYS", "库存周转天数", round2(num(capital.get("库存周转天数"))), UNIT_DAY,
                null, UNIT_DAY, "模拟补充；期初期末平均库存/销售成本×期间天数"));
        kpis.add(kpi("TURNOVER", "年化周转率", round2(num(capital.get("年化周转率"))), "次", null,
                "次", "模拟补充；年化口径"));
        ChapterFacts.Series trend = monthSeries(ctx, "库存余额趋势", UNIT_WAN,
                month -> wan(wideRow(ctx, month).get("库存")), "computed:monthly-basis");
        ChapterFacts.Series agingStructure = batchAgingStructure(ctx);
        ChapterFacts page = new ChapterFacts(kpis, List.of(), List.of(trend, agingStructure),
                List.of(yearBudgetTable(ctx)), issues, List.of(), List.of(),
                sources(ctx, SHEET_INVENTORY_BATCH));
        String conclusion = "结论期末库存余额 " + format(wan(inventory)) + " 万元；库存周转天数 "
                + format(round2(num(capital.get("库存周转天数")))) + " 天；年化周转率 "
                + format(round2(num(capital.get("年化周转率")))) + " 次。";

        List<Map<String, String>> batches = ctx.reader().rows(SHEET_INVENTORY_BATCH, ctx.period());
        BigDecimal sampleBalance = sumField(batches, "结存金额");
        BigDecimal impairment = BigDecimal.ZERO;
        BigDecimal cleanupTarget = BigDecimal.ZERO;
        for (Map<String, String> row : batches) {
            BigDecimal book = num(row.get("结存金额"));
            BigDecimal nrv = num(row.get("可变现净值"));
            if (book != null && nrv != null && book.compareTo(nrv) > 0) {
                impairment = impairment.add(book.subtract(nrv));
            }
            BigDecimal target = num(row.get("模拟清理目标"));
            if (target != null) cleanupTarget = cleanupTarget.add(target);
        }
        List<Map<String, String>> stocking = ctx.reader().rows(SHEET_STOCKING_PLAN, ctx.period());
        BigDecimal planTotal = sumField(stocking, "计划备货量");
        BigDecimal demandTotal = sumField(stocking, "实际需求量");
        BigDecimal deviation = percent(ratio(delta(planTotal, demandTotal), demandTotal));
        List<ChapterFacts.Kpi> slowKpis = new ArrayList<>();
        slowKpis.add(kpi("SAMPLE", "专项样本余额", wan(sampleBalance), UNIT_WAN, null, UNIT_WAN,
                "模拟补充；完整批次与源库存余额勾稽"));
        slowKpis.add(kpi("STOCK_DEV", "备货预测偏差", deviation, UNIT_PERCENT, null, UNIT_PP,
                "模拟补充；Σ计划与需求差额/Σ实际需求"));
        slowKpis.add(kpi("IMPAIRMENT", "潜在跌价准备", wan(impairment), UNIT_WAN, null, UNIT_WAN,
                "模拟补充；账面成本减模拟可变现净值，非正式计提"));
        slowKpis.add(kpi("CLEANUP", "模拟会审清理目标", wan(cleanupTarget), UNIT_WAN, null, UNIT_WAN,
                "模拟补充；模拟会审目标，不代表真实审批"));
        List<String> stockLabels = new ArrayList<>();
        List<BigDecimal> stockDevValues = new ArrayList<>();
        for (Map<String, String> row : stocking) {
            stockLabels.add(row.get("产品编码"));
            stockDevValues.add(percent(ratio(delta(num(row.get("计划备货量")),
                    num(row.get("实际需求量"))), num(row.get("实际需求量")))));
        }
        ChapterFacts.Series stockDev = new ChapterFacts.Series("模拟备货计划偏差", UNIT_PERCENT,
                stockLabels, List.of(new ChapterFacts.NamedSeries("偏差率", stockDevValues)),
                SHEET_STOCKING_PLAN);
        List<Map<String, String>> disposal = ctx.reader().rows(SHEET_DISPOSAL, ctx.period());
        List<String> pathLabels = new ArrayList<>();
        List<BigDecimal> pathValues = new ArrayList<>();
        List<List<String>> pathRows = new ArrayList<>();
        for (Map<String, String> row : disposal) {
            pathLabels.add(row.get("路径"));
            pathValues.add(wan(num(row.get("处置金额"))));
            pathRows.add(List.of(text(row, "路径"), text(row, "处置金额"), text(row, "预计让利"),
                    text(row, "预计回款"), text(row, "状态")));
        }
        ChapterFacts.Series cleanup = new ChapterFacts.Series("模拟库存清理路径", UNIT_WAN, pathLabels,
                List.of(new ChapterFacts.NamedSeries("处置金额", pathValues)), SHEET_DISPOSAL);
        List<List<String>> batchRows = new ArrayList<>();
        for (Map<String, String> row : batches) {
            batchRows.add(List.of(text(row, "批次编号"), text(row, "库龄天数"), text(row, "结存金额"),
                    text(row, "跌价准备")));
        }
        ChapterFacts.Table batchTable = new ChapterFacts.Table("专项库龄与减值风险",
                List.of("批次", "库龄天数", "结存金额（元）", "跌价准备（元）"), batchRows,
                batchRows.isEmpty() ? "本期无专项批次样本" : "");
        ChapterFacts.Table pathTable = new ChapterFacts.Table("呆滞清理路径",
                List.of("路径", "处置金额（元）", "预计让利（元）", "预计回款（元）", "状态"), pathRows,
                pathRows.isEmpty() ? "本期无处置方案" : "");
        String slowConclusion = "结论专项样本余额 " + format(wan(sampleBalance)) + " 万元；备货预测偏差 "
                + format(deviation) + " %；潜在跌价准备 " + format(wan(impairment))
                + " 万元。清理金额为模拟方案，不代表已经实现的回款或收益。";
        ChapterFacts slowPage = new ChapterFacts(slowKpis, List.of(),
                List.of(stockDev, agingStructure, cleanup), List.of(batchTable, pathTable), issues,
                List.of(), List.of(), sources(ctx, SHEET_INVENTORY_BATCH));
        return chapter(List.of(
                new ChapterFacts.PageBlock("sales-inventory", "库存周转与呆滞构成", conclusion, page),
                new ChapterFacts.PageBlock("sales-slow-stock", "呆滞专项", slowConclusion, slowPage)),
                issues, sources(ctx, SHEET_INVENTORY_BATCH));
    }

    private ChapterFacts.Series batchAgingStructure(ReportChapterComposer.Context ctx) {
        String[] segments = {"0–30天", "31–60天", "61–89天", "90–180天", "181天及以上"};
        BigDecimal[] sums = new BigDecimal[5];
        java.util.Arrays.fill(sums, BigDecimal.ZERO);
        for (Map<String, String> row : ctx.reader().rows(SHEET_INVENTORY_BATCH, ctx.period())) {
            BigDecimal days = num(row.get("库龄天数"));
            BigDecimal amount = num(row.get("结存金额"));
            if (days == null || amount == null) continue;
            int index = days.compareTo(new BigDecimal("30")) <= 0 ? 0
                    : days.compareTo(new BigDecimal("60")) <= 0 ? 1
                    : days.compareTo(new BigDecimal("89")) <= 0 ? 2
                    : days.compareTo(new BigDecimal("180")) <= 0 ? 3 : 4;
            sums[index] = sums[index].add(amount);
        }
        List<BigDecimal> values = new ArrayList<>();
        for (BigDecimal sum : sums) values.add(wan(sum));
        return new ChapterFacts.Series("完整补充批次库龄结构", UNIT_WAN, List.of(segments),
                List.of(new ChapterFacts.NamedSeries("结存金额", values)), SHEET_INVENTORY_BATCH);
    }


    // ===== D01 chapter 07: rolling forecast / scenarios =====

    private ChapterFacts salesForecast(ReportChapterComposer.Context ctx, List<ChapterFacts.Issue> issues) {
        List<Map<String, String>> scenarios = ctx.reader().rows(SHEET_SCENARIO, ctx.period());
        Map<String, String> base = scenarioByName(scenarios, "基准");
        BigDecimal yearRevenue = num(base.get("全年收入"));
        BigDecimal yearGross = num(base.get("全年毛利"));
        BigDecimal yearCollection = num(base.get("全年回款"));
        List<Map<String, String>> priorScenarios = ctx.reader().rows(SHEET_SCENARIO,
                previousMonth(ctx.period()));
        BigDecimal priorYearRevenue = num(scenarioByName(priorScenarios, "基准").get("全年收入"));
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(kpi("YEAR_REV", "全年收入预测", wan(yearRevenue), UNIT_WAN, null, UNIT_WAN,
                "模拟补充；已发生月份+剩余月份预测"));
        kpis.add(kpi("YEAR_GM", "全年毛利预测", wan(yearGross), UNIT_WAN, null, UNIT_WAN,
                "模拟补充；年内毛利+未来情景收入−成本"));
        kpis.add(kpi("YEAR_COLLECTION", "全年回款预测", wan(yearCollection), UNIT_WAN, null, UNIT_WAN,
                "模拟补充；年内回款+未来模拟收款计划"));
        kpis.add(kpi("FORECAST_ADJUST", "较上月预测调整",
                percent(ratio(delta(yearRevenue, priorYearRevenue), priorYearRevenue)), UNIT_PERCENT,
                null, UNIT_PP, "模拟补充；上月模拟预测基准采用上月收入"));
        ChapterFacts.Series yearChart = fullYearRevenueSeries(ctx);
        List<List<String>> assumptionRows = new ArrayList<>();
        for (Map<String, String> row : scenarios) {
            assumptionRows.add(List.of(text(row, "情景"), text(row, "全年收入"), text(row, "概率"),
                    "演示假设，非已实现结果 / " + ctx.period()));
        }
        ChapterFacts.Table assumptions = new ChapterFacts.Table("关键假设与风险",
                List.of("假设 / 风险项", "量化影响", "概率", "依据 / 形成日期"), assumptionRows, "");
        String conclusion = "结论全年收入预测 " + format(wan(yearRevenue)) + " 万元；全年毛利预测 "
                + format(wan(yearGross)) + " 万元；全年回款预测 " + format(wan(yearCollection))
                + " 万元。6 月前使用模拟比较基准，虚线表示报告月之后的预测。";
        ChapterFacts page = new ChapterFacts(kpis, List.of(), List.of(yearChart),
                List.of(assumptions, yearBudgetTable(ctx)), issues, List.of(), List.of(),
                sources(ctx, "computed:forecast-ledger"));

        List<ChapterFacts.Kpi> scenarioKpis = new ArrayList<>();
        List<String> scenarioLabels = new ArrayList<>();
        List<BigDecimal> scenarioValues = new ArrayList<>();
        List<List<String>> scenarioRows = new ArrayList<>();
        for (String name : List.of("乐观", "基准", "悲观")) {
            Map<String, String> row = scenarioByName(scenarios, name);
            scenarioKpis.add(kpi("SCENARIO_" + name, name + "情景全年收入", wan(num(row.get("全年收入"))),
                    UNIT_WAN, null, UNIT_WAN, "模拟补充；显式销量、价格、成本假设"));
            scenarioLabels.add(name);
            scenarioValues.add(wan(num(row.get("全年收入"))));
            scenarioRows.add(List.of(name, text(row, "概率"), text(row, "全年收入"), text(row, "全年毛利"),
                    text(row, "触发条件"), text(row, "联动预案"), text(row, "状态")));
        }
        ChapterFacts.Series scenarioChart = new ChapterFacts.Series("三情景全年收入", UNIT_WAN,
                scenarioLabels, List.of(new ChapterFacts.NamedSeries("全年收入", scenarioValues)),
                SHEET_SCENARIO);
        ChapterFacts.Table scenarioTable = new ChapterFacts.Table("情景触发条件与预案",
                List.of("情景", "概率", "全年收入（元）", "全年毛利（元）", "触发条件", "联动预案", "假设状态"),
                scenarioRows, "");
        String scenarioConclusion = "结论三情景全年收入：乐观 " + format(wan(num(scenarioByName(scenarios,
                "乐观").get("全年收入")))) + " 万元、基准 " + format(wan(yearRevenue)) + " 万元、悲观 "
                + format(wan(num(scenarioByName(scenarios, "悲观").get("全年收入"))))
                + " 万元。情景金额不可相加，概率与触发条件取模拟方案。";
        ChapterFacts scenarioPage = new ChapterFacts(scenarioKpis, List.of(), List.of(scenarioChart),
                List.of(scenarioTable), issues, List.of(), List.of(), sources(ctx, SHEET_SCENARIO));
        return chapter(List.of(
                new ChapterFacts.PageBlock("sales-forecast", "全年滚动预测与关键假设", conclusion, page),
                new ChapterFacts.PageBlock("sales-scenarios", "三情景敏感性测算", scenarioConclusion,
                        scenarioPage)), issues, sources(ctx, SHEET_SCENARIO));
    }

    private Map<String, String> scenarioByName(List<Map<String, String>> scenarios, String name) {
        for (Map<String, String> row : scenarios) {
            if (name.equals(row.get("情景"))) return row;
        }
        return java.util.Collections.emptyMap();
    }

    private ChapterFacts.Series fullYearRevenueSeries(ReportChapterComposer.Context ctx) {
        int year = YearMonth.parse(ctx.period()).getYear();
        List<String> labels = new ArrayList<>();
        List<BigDecimal> actuals = new ArrayList<>();
        List<BigDecimal> forecasts = new ArrayList<>();
        Map<String, BigDecimal> rolling = new LinkedHashMap<>();
        for (String month : ctx.months()) {
            for (Map<String, String> row : ctx.reader().rows(SHEET_ROLLING, month)) {
                rolling.put(row.get("预测月份"), num(row.get("预测收入_元")));
            }
        }
        for (int m = 1; m <= 12; m++) {
            String month = YearMonth.of(year, m).toString();
            boolean future = month.compareTo(ctx.period()) > 0;
            labels.add(future ? month + " 预测" : month);
            if (future) {
                actuals.add(null);
                forecasts.add(wan(rolling.get(month)));
            } else {
                BigDecimal value = metric(ctx, "REV", month);
                actuals.add(wan(value));
                forecasts.add(m == YearMonth.parse(ctx.period()).getMonthValue() ? wan(value) : null);
            }
        }
        return new ChapterFacts.Series("全年收入：已发生期间与未来模拟预测", UNIT_WAN, labels,
                List.of(new ChapterFacts.NamedSeries("已发生", actuals),
                        new ChapterFacts.NamedSeries("预测", forecasts)), "computed:forecast-ledger");
    }

    // ===== D01 chapter 08: plan / closure / followup =====

    private ChapterFacts salesPlan(ReportChapterComposer.Context ctx, List<ChapterFacts.Issue> issues) {
        List<Map<String, String>> recompute = ctx.reader().rows(SHEET_FORECAST, ctx.period());
        Map<String, String> model = java.util.Collections.emptyMap();
        for (Map<String, String> row : recompute) {
            String report = row.get("报告");
            if ((D01_DEPT.equals(report) || "dept_D01".equals(report) || "销售部".equals(report))
                    && "REV".equals(row.get("指标"))) {
                model = row;
                break;
            }
        }
        BigDecimal forecastValue = num(model.get("预测"));
        BigDecimal currentValue = num(model.get("实际"));
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        kpis.add(kpi("REV_FORECAST", "确认净收入", forecastValue, UNIT_YUAN, null, UNIT_YUAN,
                text(model, "入选方法") + " · " + text(model, "状态")));
        ChapterFacts.Series forecastChart = forecastSeries(ctx, model);
        List<ChapterFacts.Table> tables = new ArrayList<>();
        tables.add(new ChapterFacts.Table("重点指标预测",
                List.of("指标", "下期目标（选填）", "本期实际 / 模拟基线", "下期数据预测", "较本期变化", "方法与依据"),
                model.isEmpty() ? List.of() : List.of(List.of(text(model, "名称"), "",
                        format(currentValue), format(forecastValue),
                        format(delta(forecastValue, currentValue)),
                        text(model, "入选方法") + " · " + text(model, "状态"))),
                model.isEmpty() ? MISSING_REASON : ""));
        List<List<String>> measureRows = new ArrayList<>();
        for (Map<String, String> row : ctx.reader().rows(SHEET_MEASURE, null)) {
            if (!D01_DEPT.equals(row.get("主责部门编码"))) continue;
            measureRows.add(List.of(text(row, "行动编码"), text(row, "问题描述"),
                    text(row, "主责部门编码"), text(row, "截止日期"), text(row, "状态"),
                    text(row, "验收指标")));
        }
        tables.add(new ChapterFacts.Table("已登记措施与承诺",
                List.of("行动编号", "事项", "责任人", "截止日", "状态", "验证要求"), measureRows,
                measureRows.isEmpty() ? "未登记措施" : ""));
        List<List<String>> issueRows = new ArrayList<>();
        for (ChapterFacts.Issue issue : issues) {
            issueRows.add(List.of(issue.name() + " / " + issue.objectKey(), format(issue.observed()),
                    issue.explanation(), issue.suggestion(), String.join("/", issue.owners())));
        }
        tables.add(new ChapterFacts.Table("本部门待核实问题与建议",
                List.of("问题与对象", "观察值", "原因假设", "建议核查", "候选协同"), issueRows,
                issueRows.isEmpty() ? "本期规则未命中" : ""));
        List<List<String>> compareRows = new ArrayList<>();
        for (ChapterFacts.Issue issue : issues) {
            compareRows.add(List.of(issue.suggestion(), "按证据核实业务条件", "次月指标复核"));
        }
        tables.add(new ChapterFacts.Table("措施比较与验证",
                List.of("可讨论方向", "需验证的业务条件", "效果验证"), compareRows,
                compareRows.isEmpty() ? "本期无可讨论方向" : ""));
        tables.add(new ChapterFacts.Table("预测可靠性与数据口径",
                List.of("指标", "来源与口径", "使用历史", "回测月数", "回测MAE", "回测WAPE", "经验波动范围"),
                model.isEmpty() ? List.of() : List.of(List.of(text(model, "名称"), text(model, "依据"),
                        text(model, "连续月数") + "个月", text(model, "回测月数"), text(model, "回测MAE"),
                        "", text(model, "经验下界") + "–" + text(model, "经验上界"))), ""));
        tables.add(computedTable(ReportComputedViews.historyBasis(ctx.reader(), D01_DEPT, "REV",
                ctx.months()), "历史计算依据"));
        tables.add(computedTable(ReportComputedViews.backtest(ctx.reader(), D01_DEPT, "REV",
                ctx.months()), "逐月向前回测"));
        tables.add(computedTable(ReportComputedViews.candidates(ctx.reader(), D01_DEPT, "REV"),
                "候选方法比较"));
        String conclusion = text(model, "入选方法") + " 预测 · 确认净收入 " + format(forecastValue) + "元";
        ChapterFacts page = new ChapterFacts(kpis, List.of(), List.of(forecastChart), tables, issues,
                List.of(), List.of(), sources(ctx, SHEET_FORECAST));

        List<Map<String, String>> items = ctx.reader().rows(SHEET_SIM_ITEM, ctx.period());
        List<List<String>> mappingRows = new ArrayList<>();
        List<List<String>> milestoneRows = new ArrayList<>();
        long implemented = 0;
        long ongoing = 0;
        for (Map<String, String> row : items) {
            mappingRows.add(List.of(text(row, "主线"), text(row, "指标"), text(row, "指标"),
                    text(row, "基准值"), text(row, "本期值"), text(row, "效果状态")));
            milestoneRows.add(List.of(text(row, "截止日"), text(row, "主线"), text(row, "责任人"),
                    text(row, "目标"), text(row, "执行状态")));
            if (String.valueOf(row.get("执行状态")).contains("已实施")) implemented++;
            else ongoing++;
        }
        ChapterFacts.Series progress = new ChapterFacts.Series("模拟改善事项执行进度", "项",
                List.of("模拟已实施", "模拟实施中"),
                List.of(new ChapterFacts.NamedSeries("事项数",
                        List.of(BigDecimal.valueOf(implemented), BigDecimal.valueOf(ongoing)))),
                SHEET_SIM_ITEM);
        ChapterFacts.Table mapping = new ChapterFacts.Table("举措—问题—指标映射",
                List.of("举措", "对应问题 / 证据", "追踪 KPI", "基准值", "本期值", "验证状态"), mappingRows,
                mappingRows.isEmpty() ? "本期无登记事项" : "");
        ChapterFacts.Table milestones = new ChapterFacts.Table("后续里程碑作战节奏",
                List.of("时间节点", "事项", "责任人", "量化验收条件", "实际进展"), milestoneRows,
                milestoneRows.isEmpty() ? "本期无登记事项" : "");
        String closureConclusion = "结论已展示关联的模拟业务台账、目标或措施；模拟状态不代表真实审批、承诺或已实现收益。";
        ChapterFacts closurePage = new ChapterFacts(List.of(), List.of(), List.of(progress),
                List.of(mapping, milestones), issues, List.of(), List.of(), sources(ctx, SHEET_SIM_ITEM));

        ChapterFacts followupFacts = composer.followup(ctx);
        boolean noPrior = followupFacts.kpis().stream()
                .filter(kpi -> "items".equals(kpi.code())).findFirst()
                .map(kpi -> kpi.value() == null || kpi.value().compareTo(BigDecimal.ZERO) == 0)
                .orElse(true);
        String followupConclusion = noPrior
                ? "结论尚未登记上月改善事项；可在月报页面补充措施、实施依据和验证指标，缺记录不判定完成或有效。"
                : "结论上月及更早事项按登记口径跟踪；执行与效果分别核验，未验证不认定收益。";
        ChapterFacts.PageBlock followupPage = new ChapterFacts.PageBlock("template-followup",
                "上月改善事项与本月效果", followupConclusion, followupFacts);
        return chapter(List.of(
                new ChapterFacts.PageBlock("sales-plan", "四大主线与重点举措", conclusion, page),
                new ChapterFacts.PageBlock("sales-closure", "闭环追踪机制与作战节奏", closureConclusion,
                        closurePage),
                followupPage), issues, sources(ctx, SHEET_FORECAST));
    }

    private ChapterFacts.Series forecastSeries(ReportChapterComposer.Context ctx,
                                               Map<String, String> model) {
        List<String> labels = new ArrayList<>(monthLabels(ctx));
        String next = YearMonth.parse(ctx.period()).plusMonths(1).toString();
        labels.add(next + " 预测");
        List<BigDecimal> history = new ArrayList<>();
        List<BigDecimal> forecast = new ArrayList<>();
        List<BigDecimal> lower = new ArrayList<>();
        List<BigDecimal> upper = new ArrayList<>();
        List<String> months = monthLabels(ctx);
        for (int i = 0; i < months.size(); i++) {
            BigDecimal value = metric(ctx, "REV", months.get(i));
            history.add(value);
            forecast.add(i == months.size() - 1 ? value : null);
            lower.add(null);
            upper.add(null);
        }
        history.add(null);
        forecast.add(num(model.get("预测")));
        lower.add(num(model.get("经验下界")));
        upper.add(num(model.get("经验上界")));
        return new ChapterFacts.Series("确认净收入 · 下期数据预测", UNIT_YUAN, labels,
                List.of(new ChapterFacts.NamedSeries("历史", history),
                        new ChapterFacts.NamedSeries("预测", forecast),
                        new ChapterFacts.NamedSeries("经验下界", lower),
                        new ChapterFacts.NamedSeries("经验上界", upper)),
                "computed:backtest:REV");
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

    // ===== shared tables =====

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

    private ChapterFacts.Table yearBudgetTable(ReportChapterComposer.Context ctx) {
        BigDecimal revenue = BigDecimal.ZERO;
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal expense = BigDecimal.ZERO;
        BigDecimal collection = BigDecimal.ZERO;
        BigDecimal budgetRevenue = BigDecimal.ZERO;
        BigDecimal budgetGross = BigDecimal.ZERO;
        BigDecimal budgetExpense = BigDecimal.ZERO;
        BigDecimal budgetCollection = BigDecimal.ZERO;
        for (String month : ctx.months()) {
            Map<String, BigDecimal> wide = wideRow(ctx, month);
            revenue = add(revenue, wide.get("收入"));
            gross = add(gross, wide.get("毛利"));
            expense = add(expense, wide.get("销售费用"));
            collection = add(collection, wide.get("回款"));
            for (Map<String, String> row : ctx.reader().rows(SHEET_SALES_BUDGET, month)) {
                BigDecimal amount = multiply(num(row.get("预算数量_台")), num(row.get("预算单价_元")));
                budgetRevenue = add(budgetRevenue, amount);
                budgetGross = add(budgetGross, multiply(amount, num(row.get("目标毛利率"))));
                budgetExpense = add(budgetExpense, multiply(amount, num(row.get("目标渠道费用率"))));
            }
            budgetCollection = add(budgetCollection,
                    sumField(ctx.reader().rows(SHEET_COLLECTION_SIM, month), "承诺金额"));
        }
        List<List<String>> rows = List.of(
                List.of("年内收入", format(revenue), format(budgetRevenue),
                        format(delta(revenue, budgetRevenue)), "收入归属期，预算为模拟口径"),
                List.of("年内毛利", format(gross), format(budgetGross),
                        format(delta(gross, budgetGross)), "模拟目标比较"),
                List.of("年内销售费用", format(expense), format(budgetExpense),
                        format(delta(expense, budgetExpense)), "同口径费用重分类"),
                List.of("年内回款", format(collection), format(budgetCollection),
                        format(delta(collection, budgetCollection)), "按回款日期"));
        return new ChapterFacts.Table("年内核算及模拟预算对照",
                List.of("指标", "累计/期末值", "模拟预算/参考", "差额", "口径"), rows, "");
    }

    private ChapterFacts.Table boundaryTable() {
        List<List<String>> rows = List.of(
                List.of("按客户产品分解收入差异", "核实丢单、价格与交付节奏"),
                List.of("毛利率缺口按数量价格成本分解", "核实预算口径与模拟参照"),
                List.of("费用率与渠道 ROI 对照红线", "核实归因窗口与份额不重叠"),
                List.of("回款与逾期按账龄核实", "核实承诺回款与实际到账"));
        return new ChapterFacts.Table("经营判断与责任边界", List.of("内容", "本部门需核实"), rows, "");
    }

    private static final Map<String, String> CHART_TYPES = Map.ofEntries(
            Map.entry("近六个月收入", "line"),
            Map.entry("同口径销售费用趋势", "line"),
            Map.entry("主要对象对指标环比变化的贡献", "delta"),
            Map.entry("产品线收入与预算", "pair"),
            Map.entry("收入缺口模拟原因", "ring"),
            Map.entry("客户收入集中度", "ring"),
            Map.entry("月度毛利额", "line"),
            Map.entry("产品线毛利率", "rank"),
            Map.entry("毛利预算差异：数量、价格、成本", "waterfall"),
            Map.entry("销售费用实际与模拟预算", "pair"),
            Map.entry("完整归集销售费用趋势", "line"),
            Map.entry("渠道投入与归因新签合同", "returns"),
            Map.entry("渠道投入产出比", "bars"),
            Map.entry("月度回款", "line"),
            Map.entry("逾期应收与模拟承诺", "bars"),
            Map.entry("库存余额趋势", "line"),
            Map.entry("完整补充批次库龄结构", "stack"),
            Map.entry("模拟备货计划偏差", "delta"),
            Map.entry("模拟库存清理路径", "ring"),
            Map.entry("全年收入：已发生期间与未来模拟预测", "line"),
            Map.entry("三情景全年收入", "columns"),
            Map.entry("确认净收入 · 下期数据预测", "line"),
            Map.entry("模拟改善事项执行进度", "stack")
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

    private ChapterFacts.Series productContribution(ReportChapterComposer.Context ctx) {
        Map<String, BigDecimal> current = groupValues(ctx, SHEET_CONTRIBUTION, "产品编码", "净收入_元",
                ctx.period());
        Map<String, BigDecimal> previous = groupValues(ctx, SHEET_CONTRIBUTION, "产品编码", "净收入_元",
                previousMonth(ctx.period()));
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
        return new ChapterFacts.Series("主要对象对指标环比变化的贡献", UNIT_YUAN, labels,
                List.of(new ChapterFacts.NamedSeries("变化贡献", values)), SHEET_CONTRIBUTION);
    }

    private String topProduct(ReportChapterComposer.Context ctx) {
        ChapterFacts.Series series = productContribution(ctx);
        return series.labels().isEmpty() ? "" : series.labels().getFirst();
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

    private BigDecimal attributionAmount(List<Map<String, String>> rows, String reason) {
        BigDecimal total = BigDecimal.ZERO;
        boolean found = false;
        for (Map<String, String> row : rows) {
            if (reason.equals(row.get("原因"))) {
                BigDecimal amount = num(row.get("缺口金额"));
                if (amount != null) {
                    total = total.add(amount);
                    found = true;
                }
            }
        }
        return found ? total : null;
    }

    private ChapterFacts.Series monthSeries(ReportChapterComposer.Context ctx, String title, String unit,
                                            Function<String, BigDecimal> fn, String drill) {
        List<String> labels = monthLabels(ctx);
        List<BigDecimal> values = new ArrayList<>();
        for (String month : labels) {
            values.add(fn.apply(month));
        }
        return new ChapterFacts.Series(title, unit, labels,
                List.of(new ChapterFacts.NamedSeries(title, values)), drill);
    }

    private List<ChapterFacts.Issue> issuesFor(List<ChapterFacts.Issue> issues, List<String> owners) {
        return issues.stream()
                .filter(issue -> issue.owners().stream().anyMatch(owners::contains))
                .toList();
    }

    private Map<String, BigDecimal> wideRow(ReportChapterComposer.Context ctx, String month) {
        return ReportComputedViews.wideRow(ctx.reader(), metricValues(ctx), month);
    }

    private Map<String, BigDecimal> metricValues(ReportChapterComposer.Context ctx) {
        Map<String, BigDecimal> values = new LinkedHashMap<>();
        ctx.metrics().forEach((code, metric) -> values.put(code, metric.value()));
        return values;
    }

    private BigDecimal metric(ReportChapterComposer.Context ctx, String code) {
        return metric(ctx, code, ctx.period());
    }

    private BigDecimal metric(ReportChapterComposer.Context ctx, String code, String month) {
        List<ReportChapterComposer.MonthPoint> points = ctx.series().get(code);
        if (points != null) {
            for (ReportChapterComposer.MonthPoint point : points) {
                if (point.period().equals(month)) return point.value();
            }
        }
        return month.equals(ctx.period()) && ctx.metrics().containsKey(code)
                ? ctx.metrics().get(code).value() : null;
    }

    private BigDecimal previousMetric(ReportChapterComposer.Context ctx, String code) {
        ReportChapterComposer.FrozenMetric metric = ctx.metrics().get(code);
        return metric == null ? null : metric.previousValue();
    }

    private Map<String, String> firstRow(ReportChapterComposer.Context ctx, String sheet, String month) {
        List<Map<String, String>> rows = ctx.reader().rows(sheet, month);
        return rows.isEmpty() ? java.util.Collections.emptyMap() : rows.getFirst();
    }

    private List<String> monthLabels(ReportChapterComposer.Context ctx) {
        return ctx.months();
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

    private BigDecimal round2(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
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

    private String previousMonth(String period) {
        return YearMonth.parse(period).minusMonths(1).toString();
    }
}
