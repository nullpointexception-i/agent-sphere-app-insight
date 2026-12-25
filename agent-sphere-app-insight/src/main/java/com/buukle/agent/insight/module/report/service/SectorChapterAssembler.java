package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.pack.PackManifest;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Assembles the sector board chapters: metric chapters (KPI + composition chart + detail drill)
 * and a shared cross-month review. Customer dimensions join through order lines; the sales
 * review additionally reconciles prior-month overdue recovery against current collections.
 */
class SectorChapterAssembler {

    private static final String STATUS_COMPUTED = "COMPUTED";
    private static final String STATUS_MISSING = "MISSING_INPUT";
    private static final String MISSING_REASON = "待取数";
    private static final String UNIT_YUAN = "元";
    private static final String UNIT_UNIT = "台";
    private static final String UNIT_KWH = "kWh";
    private static final String UNIT_WAN = "万元";
    private static final String UNASSIGNED_CUSTOMER = "未归属客户";
    private static final String SHEET_CONTRIBUTION = "订单贡献核算";
    private static final String SHEET_ORDER = "销售订单明细";
    private static final String SHEET_CASH = "现金收支流水";
    private static final String SHEET_RECEIVABLE = "月末应收账龄";
    private static final String SHEET_RD_INPUT = "研发项目月度投入";
    private static final String SHEET_TRIAL_BASIS = "试产最终合格数量依据";
    private static final String SHEET_WORK_ORDER = "生产工单与成本";
    private static final String SHEET_ENERGY = "能源消耗";
    private static final String SHEET_SIM_ITEM = "模拟改善事项";

    private record MetricSpec(String sheet, String valueField, String dimension, String filterField,
                              String filterValue, boolean joinCustomer, String unit, String title,
                              String chartType) {
    }

    private final ReportChapterComposer composer;

    SectorChapterAssembler(ReportChapterComposer composer) {
        this.composer = composer;
    }

    boolean supports(String componentKey) {
        return metricSpec(componentKey) != null || "sector-review".equals(componentKey);
    }

    ReportChapterComposer.Composed compose(ReportChapterComposer.Context ctx,
                                           PackManifest.ReportChapter chapter,
                                           List<ChapterFacts.Issue> issues) {
        boolean reviewChapter = "sector-review".equals(chapter.componentKey());
        ChapterFacts facts = reviewChapter ? review(ctx, issues)
                : metricChapter(ctx, chapter.componentKey(), issues);
        String headline = facts.pages().isEmpty() ? "" : facts.pages().getFirst().conclusion();
        if (reviewChapter) {
            String analysis = reviewAnalysis(ctx);
            return new ReportChapterComposer.Composed(headline, analysis, reviewAction(ctx), facts);
        }
        String key = chapter.componentKey();
        ChapterFacts pageFacts = facts.pages().isEmpty() ? facts
                : facts.pages().getFirst().facts();
        String analysis = metricAnalysis(key, pageFacts);
        return new ReportChapterComposer.Composed(headline, analysis, metricAction(key), facts);
    }

    private MetricSpec metricSpec(String key) {
        return switch (key) {
            case "sector-revenue" -> new MetricSpec(SHEET_CONTRIBUTION, "净收入_元", "客户编码",
                    null, null, true, UNIT_YUAN, "确认净收入", "ring");
            case "sector-contribution" -> new MetricSpec(SHEET_CONTRIBUTION, "订单贡献_元", "客户编码",
                    null, null, true, UNIT_YUAN, "订单贡献", "rank");
            case "sector-cash" -> new MetricSpec(SHEET_CASH, "流入_元", "客户编码",
                    "业务类型", "销售回款", true, UNIT_YUAN, "当月实际回款", "bars");
            case "sector-overdue" -> new MetricSpec(SHEET_RECEIVABLE, "逾期余额_元", "客户编码",
                    null, null, false, UNIT_YUAN, "月末逾期应收", "ring");
            case "sector-investment" -> new MetricSpec(SHEET_RD_INPUT, "投入_元", "研发项目编码",
                    null, null, false, UNIT_YUAN, "项目月度投入", "ring");
            case "sector-trial" -> new MetricSpec(SHEET_TRIAL_BASIS, "最终合格数_台", "研发项目编码",
                    null, null, false, UNIT_UNIT, "试产最终合格数量", "columns");
            case "sector-output" -> new MetricSpec(SHEET_WORK_ORDER, "最终合格产量_台", "产线编码",
                    null, null, false, UNIT_UNIT, "合格完工量", "bars");
            case "sector-cost" -> new MetricSpec(SHEET_WORK_ORDER, "实际总成本_元", "产线编码",
                    null, null, false, UNIT_YUAN, "工单实际总成本", "ring");
            case "sector-power" -> new MetricSpec(SHEET_ENERGY, "用量_千瓦时", "产线编码",
                    "能源类型", "电", false, UNIT_KWH, "产线用电量", "columns");
            default -> null;
        };
    }

    private List<String> metricKeys(String perspective) {
        return switch (perspective) {
            case "sector_sales" -> List.of("sector-revenue", "sector-contribution", "sector-cash",
                    "sector-overdue");
            case "sector_rd" -> List.of("sector-investment", "sector-trial");
            case "sector_production" -> List.of("sector-output", "sector-cost", "sector-power");
            default -> List.of();
        };
    }

    private String deptOf(String perspective) {
        return switch (perspective) {
            case "sector_sales" -> "D01";
            case "sector_rd" -> "D03";
            case "sector_production" -> "D06";
            default -> "";
        };
    }

    // ===== metric chapters =====

    private ChapterFacts metricChapter(ReportChapterComposer.Context ctx, String key,
                                       List<ChapterFacts.Issue> issues) {
        MetricSpec spec = metricSpec(key);
        Map<String, BigDecimal> byDimension = aggregate(ctx, spec, ctx.period());
        BigDecimal total = total(byDimension);
        BigDecimal previous = total(aggregate(ctx, spec, previousMonth(ctx.period())));
        List<String> labels = new ArrayList<>(byDimension.keySet());
        List<BigDecimal> values = byDimension.values().stream().map(value -> display(spec, value)).toList();
        List<ChapterFacts.Kpi> kpis = relatedKpis(ctx);
        ChapterFacts.Series chart = new ChapterFacts.Series(spec.title(), displayUnit(spec), labels,
                List.of(new ChapterFacts.NamedSeries(spec.title(), values)), spec.sheet(),
                spec.chartType());
        List<BigDecimal> rawTrendValues = new ArrayList<>();
        for (String month : ctx.months()) {
            rawTrendValues.add(total(aggregate(ctx, spec, month)));
        }
        List<BigDecimal> trendValues = rawTrendValues.stream().map(value -> display(spec, value)).toList();
        ChapterFacts.Series trend = new ChapterFacts.Series(spec.title() + " · 分月变化",
                displayUnit(spec), monthLabels(ctx),
                List.of(new ChapterFacts.NamedSeries(spec.title(), trendValues)), spec.sheet(), "line");
        ChapterFacts.Table detail = detailTable(ctx, key, spec);
        String conclusion = conclusion(spec, total, previous);
        ChapterFacts page = new ChapterFacts(kpis, ribbon(key, spec, rawTrendValues),
                List.of(trend, chart), List.of(detail),
                issues, List.of(), List.of(), sources(ctx, spec.sheet()));
        return chapter(List.of(new ChapterFacts.PageBlock(key.substring("sector-".length()),
                spec.title(), conclusion, page)), issues, sources(ctx, spec.sheet()));
    }

    private List<ChapterFacts.Kpi> relatedKpis(ReportChapterComposer.Context ctx) {
        List<ChapterFacts.Kpi> kpis = new ArrayList<>();
        for (String key : metricKeys(ctx.perspective())) {
            MetricSpec spec = metricSpec(key);
            BigDecimal current = total(aggregate(ctx, spec, ctx.period()));
            BigDecimal previous = total(aggregate(ctx, spec, previousMonth(ctx.period())));
            kpis.add(new ChapterFacts.Kpi(key, spec.title(), display(spec, current),
                    displayUnit(spec), current == null || previous == null ? null
                            : display(spec, current.subtract(previous)), displayUnit(spec),
                    current == null ? STATUS_MISSING : STATUS_COMPUTED,
                    current == null ? MISSING_REASON : null, spec.title() + "按维度合计"));
        }
        return kpis;
    }

    private String conclusion(MetricSpec spec, BigDecimal current, BigDecimal previous) {
        if (current == null) return spec.title() + "本期暂无已发布业务数据";
        String headline = spec.title() + " " + format(display(spec, current)) + " " + displayUnit(spec);
        if (previous == null) return headline + "，暂无上月可比数据";
        BigDecimal delta = current.subtract(previous);
        if (delta.signum() == 0) return headline + "，环比持平";
        return headline + "，环比" + (delta.signum() > 0 ? "增加 " : "减少 ")
                + format(display(spec, delta.abs())) + " " + displayUnit(spec);
    }

    private List<ChapterFacts.RibbonItem> ribbon(String key, MetricSpec spec,
                                                 List<BigDecimal> rawTrendValues) {
        List<BigDecimal> values = rawTrendValues.stream()
                .filter(java.util.Objects::nonNull).toList();
        if (values.isEmpty()) return List.of();
        boolean closingBalance = "sector-overdue".equals(key);
        BigDecimal aggregate = closingBalance ? values.getLast()
                : values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal maximum = Collections.max(values);
        BigDecimal minimum = Collections.min(values);
        BigDecimal first = values.getFirst();
        BigDecimal last = values.getLast();
        String unit = displayUnit(spec);
        return List.of(
                new ChapterFacts.RibbonItem(closingBalance ? "closingBalance" : "cumulative",
                        display(spec, aggregate), unit),
                new ChapterFacts.RibbonItem("max", display(spec, maximum), unit),
                new ChapterFacts.RibbonItem("min", display(spec, minimum), unit),
                new ChapterFacts.RibbonItem("vsFirst", display(spec, last.subtract(first)), unit));
    }

    private String metricAnalysis(String key, ChapterFacts facts) {
        String basis = metricBasis(key);
        ChapterFacts.Kpi current = facts.kpis().stream()
                .filter(kpi -> kpi.code().equals(key)).findFirst().orElse(null);
        if (current == null || current.value() == null) return "本期暂无已发布业务数据。" + basis;
        if (current.value().signum() == 0) return "本月合计为零。" + basis;
        ChapterFacts.Series distribution = facts.series().size() > 1
                ? facts.series().getLast() : null;
        BigDecimal topValue = null;
        String topLabel = "";
        if (distribution != null && !distribution.series().isEmpty()) {
            List<BigDecimal> values = distribution.series().getFirst().values();
            for (int index = 0; index < values.size(); index++) {
                BigDecimal value = values.get(index);
                if (value != null && (topValue == null || value.compareTo(topValue) > 0)) {
                    topValue = value;
                    topLabel = distribution.labels().get(index);
                }
            }
        }
        if (topValue == null || current.value().signum() < 0) {
            return "本月合计 " + format(current.value()) + " " + current.unit() + "。" + basis;
        }
        BigDecimal share = topValue.divide(current.value(), 6, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP);
        return topLabel + " 为 " + format(topValue) + " " + current.unit()
                + "，占本月合计的 " + format(share) + "%。" + basis;
    }

    private String metricBasis(String key) {
        return switch (key) {
            case "sector-revenue" -> "按签收确认净收入，扣减订单折让和退款。";
            case "sector-contribution" -> "按订单净收入扣减销售成本及渠道履约费用。";
            case "sector-cash" -> "按银行到账月份汇总，可能包含以前月份确认的收入。";
            case "sector-overdue" -> "按月末未收余额和到期日确认逾期。";
            case "sector-investment" -> "按本月项目实际归集金额展示，投入进度需结合研发里程碑评估。";
            case "sector-trial" -> "仅统计试产最终合格数量，不与量产工单重复累计。";
            case "sector-output" -> "按完工工单最终合格量统计，入库时间可能跨月。";
            case "sector-cost" -> "按工单归集材料、人工和制造费用。";
            case "sector-power" -> "结合产量与工时分析产线耗电差异。";
            default -> "";
        };
    }

    private String metricAction(String key) {
        return switch (key) {
            case "sector-revenue" -> "按客户核对签收、折让与退款，定位净收入变化的订单。";
            case "sector-contribution" -> "逐单核对售价、直接成本与渠道履约费用，优先复查低贡献订单。";
            case "sector-cash" -> "将银行到账流水匹配到订单，区分往期回款和本期销售。";
            case "sector-overdue" -> "核对逾期客户的账龄与回款承诺，按到期日安排催收。";
            case "sector-investment" -> "将项目支出与里程碑逐项核对，明确下阶段验收条件。";
            case "sector-trial" -> "对照试产计划、合格结果和异常记录，确认量产前置条件。";
            case "sector-output" -> "对照各产线工单计划，逐项核实合格完工量与入库差异。";
            case "sector-cost" -> "结合产品结构分解材料、人工与制造费用，核对工单归集。";
            case "sector-power" -> "按产线核对电表读数、开机时长与合格产量。";
            default -> "";
        };
    }

    private List<String> monthLabels(ReportChapterComposer.Context ctx) {
        return ctx.months().stream().map(month -> Integer.parseInt(month.substring(5)) + "月").toList();
    }

    private BigDecimal display(MetricSpec spec, BigDecimal value) {
        if (value == null) return null;
        return UNIT_YUAN.equals(spec.unit()) ? value.divide(BigDecimal.valueOf(10000), 2, RoundingMode.HALF_UP)
                : value.setScale(2, RoundingMode.HALF_UP);
    }

    private String displayUnit(MetricSpec spec) {
        return UNIT_YUAN.equals(spec.unit()) ? UNIT_WAN : spec.unit();
    }

    private Map<String, BigDecimal> aggregate(ReportChapterComposer.Context ctx, MetricSpec spec,
                                              String month) {
        ReportChapterComposer.FactFilter filter = spec.filterField() == null ? null
                : new ReportChapterComposer.FactFilter(spec.filterField(), spec.filterValue());
        Map<String, String> customerByLine = spec.joinCustomer() ? customerByLine(ctx, month)
                : java.util.Collections.emptyMap();
        Map<String, BigDecimal> byDimension = new LinkedHashMap<>();
        for (Map<String, String> row : ctx.reader().rows(spec.sheet(), month, filter)) {
            String dimension = spec.joinCustomer()
                    ? customerByLine.get(row.get("订单行编码")) : row.get(spec.dimension());
            BigDecimal value = num(row.get(spec.valueField()));
            if (value == null || value.signum() == 0) continue;
            if (spec.joinCustomer() && (dimension == null || dimension.isBlank())) {
                dimension = UNASSIGNED_CUSTOMER;
            }
            if (dimension == null || dimension.isBlank()) continue;
            byDimension.merge(dimension, value, BigDecimal::add);
        }
        return byDimension;
    }

    private Map<String, String> customerByLine(ReportChapterComposer.Context ctx, String month) {
        Map<String, String> map = new LinkedHashMap<>();
        java.util.Set<String> months = new java.util.LinkedHashSet<>();
        if (month != null) months.add(month);
        months.addAll(ctx.months());
        for (String sourceMonth : months) {
            for (Map<String, String> row : ctx.reader().rows(SHEET_ORDER, sourceMonth)) {
                String line = row.get("订单行编码");
                String customer = row.get("客户编码");
                if (line != null && !line.isBlank() && customer != null && !customer.isBlank()) {
                    map.putIfAbsent(line, customer);
                }
            }
        }
        return map;
    }

    private ChapterFacts.Table detailTable(ReportChapterComposer.Context ctx, String key,
                                           MetricSpec spec) {
        List<String> columns = detailColumns(key);
        List<List<String>> rows = new ArrayList<>();
        ReportChapterComposer.FactFilter filter = spec.filterField() == null ? null
                : new ReportChapterComposer.FactFilter(spec.filterField(), spec.filterValue());
        Map<String, String> customerByLine = spec.joinCustomer() ? customerByLine(ctx, ctx.period())
                : java.util.Collections.emptyMap();
        Map<String, Map<String, String>> orderByLine = new LinkedHashMap<>();
        if (spec.joinCustomer()) {
            for (Map<String, String> row : ctx.reader().rows(SHEET_ORDER, ctx.period())) {
                orderByLine.put(row.get("订单行编码"), row);
            }
        }
        for (Map<String, String> row : ctx.reader().rows(spec.sheet(), ctx.period(), filter)) {
            Map<String, String> order = orderByLine.getOrDefault(row.get("订单行编码"),
                    java.util.Collections.emptyMap());
            List<String> cells = new ArrayList<>();
            for (String column : columns) {
                cells.add(detailCell(key, column, row, order, customerByLine));
            }
            rows.add(cells);
        }
        return new ChapterFacts.Table(spec.title() + "明细", columns, rows,
                rows.isEmpty() ? MISSING_REASON : "");
    }

    private List<String> detailColumns(String key) {
        return switch (key) {
            case "sector-revenue" -> List.of("客户编码", "确认净收入_元", "订单行编码", "产品编码",
                    "签收数量_台");
            case "sector-contribution" -> List.of("客户编码", "贡献_元", "订单行编码", "产品编码",
                    "确认净收入_元", "销售成本_元", "平台费_元", "推广费_元", "正常运费_元",
                    "加急运费_元", "售后费_元");
            case "sector-cash" -> List.of("客户编码", "已回款_元", "应收记录编码", "订单行编码",
                    "实际回款日期");
            case "sector-overdue" -> List.of("客户编码", "逾期余额_元", "应收记录编码", "订单行编码",
                    "快照日期", "到期日期");
            case "sector-investment" -> List.of("研发项目编码", "投入_元", "产品编码", "工作内容",
                    "会计处理");
            case "sector-trial" -> List.of("研发项目编码", "试产批次", "产品编码", "试产数量_台",
                    "最终合格数_台", "结论");
            case "sector-output" -> List.of("产线编码", "生产工单号", "产品编码", "最终合格产量_台",
                    "实际总成本_元");
            case "sector-cost" -> List.of("产线编码", "生产工单号", "实际材料成本_元", "实际人工成本_元",
                    "实际制造费用_元", "实际总成本_元", "最终合格产量_台");
            case "sector-power" -> List.of("产线编码", "用量_千瓦时", "单价_元每千瓦时", "费用_元");
            default -> List.of();
        };
    }

    private String detailCell(String key, String column, Map<String, String> row,
                              Map<String, String> order, Map<String, String> customerByLine) {
        if ("客户编码".equals(column) && !row.containsKey("客户编码")) {
            return customerByLine.getOrDefault(row.get("订单行编码"), UNASSIGNED_CUSTOMER);
        }
        return switch (column) {
            case "确认净收入_元" -> key.equals("sector-revenue") ? text(row, "净收入_元")
                    : text(order, "已确认净收入_元");
            case "签收数量_台" -> text(order, "数量_台");
            case "贡献_元" -> text(row, "订单贡献_元");
            case "正常运费_元" -> text(row, "普通运费_元");
            case "已回款_元" -> text(row, "流入_元");
            case "实际回款日期" -> text(row, "日期");
            default -> text(row, column);
        };
    }

    // ===== cross-month review =====

    private ChapterFacts review(ReportChapterComposer.Context ctx, List<ChapterFacts.Issue> issues) {
        String prior = previousMonth(ctx.period());
        String dept = deptOf(ctx.perspective());
        List<ChapterFacts.Series> series = new ArrayList<>();
        List<ChapterFacts.Table> tables = new ArrayList<>();
        if ("sector_sales".equals(ctx.perspective())) {
            ReportComputedViews.Recovery recovery = ReportComputedViews.overdueRecovery(ctx.reader(),
                    ctx.period());
            List<String> labels = new ArrayList<>(recovery.byCustomer().keySet());
            List<BigDecimal> values = recovery.byCustomer().values().stream()
                    .map(value -> value.divide(BigDecimal.valueOf(10000), 2, RoundingMode.HALF_UP)).toList();
            series.add(new ChapterFacts.Series("上月逾期账款，本月收回多少", UNIT_WAN, labels,
                    List.of(new ChapterFacts.NamedSeries("本月收回旧欠", values)),
                    "computed:overdue-recovery", "columns"));
            tables.add(computedTable(recovery.rows(), "上月末账龄与本月到账逐笔匹配"));
        }
        for (String key : metricKeys(ctx.perspective())) {
            MetricSpec spec = metricSpec(key);
            BigDecimal current = total(aggregate(ctx, spec, ctx.period()));
            BigDecimal previous = total(aggregate(ctx, spec, prior));
            series.add(new ChapterFacts.Series(spec.title() + "两期对照", displayUnit(spec),
                    List.of(prior, ctx.period()),
                    List.of(new ChapterFacts.NamedSeries(spec.title(),
                            java.util.Arrays.asList(display(spec, previous), display(spec, current)))),
                    spec.sheet(), "columns"));
        }
        List<List<String>> itemRows = new ArrayList<>();
        for (Map<String, String> row : ctx.reader().rows(SHEET_SIM_ITEM, prior)) {
            if (!dept.isEmpty() && !dept.equals(row.get("部门编码"))) continue;
            itemRows.add(List.of(text(row, "事项编号"), text(row, "主线"), text(row, "执行状态"),
                    text(row, "责任人"), text(row, "截止日"), text(row, "实施证据编号")));
        }
        tables.add(new ChapterFacts.Table("前期经营事项",
                List.of("事项编号", "事项", "状态", "责任人", "期限", "实施依据"), itemRows,
                itemRows.isEmpty() ? "上期无登记事项" : ""));
        String conclusion = "跨月复盘 · " + metricKeys(ctx.perspective()).size() + " 项指标对照";
        ChapterFacts page = new ChapterFacts(relatedKpis(ctx), List.of(), series, tables, issues, List.of(),
                List.of(), sources(ctx, SHEET_SIM_ITEM));
        return chapter(List.of(new ChapterFacts.PageBlock("review", "上期事项与本月实绩", conclusion,
                page)), issues, sources(ctx, SHEET_SIM_ITEM));
    }

    private String reviewAnalysis(ReportChapterComposer.Context ctx) {
        if (!"sector_sales".equals(ctx.perspective())) {
            return "按两期相同范围核对 " + metricKeys(ctx.perspective()).size()
                    + " 项指标变化，未登记事项不判定完成或有效。";
        }
        ReportComputedViews.Recovery recovery = ReportComputedViews.overdueRecovery(ctx.reader(),
                ctx.period());
        BigDecimal priorOverdue = BigDecimal.ZERO;
        for (Map<String, String> row : recovery.rows()) {
            BigDecimal value = num(row.get("上月末逾期_元"));
            if (value != null) priorOverdue = priorOverdue.add(value);
        }
        return "月末逾期 " + grouped(priorOverdue) + " 元，" + ctx.period() + " 到账中有 "
                + grouped(recovery.total()) + " 元可逐笔匹配这批旧欠。";
    }

    private String reviewAction(ReportChapterComposer.Context ctx) {
        List<String> keys = metricKeys(ctx.perspective());
        return keys.isEmpty() ? "" : metricAction(keys.getFirst());
    }

    private String grouped(BigDecimal value) {
        DecimalFormat format = new DecimalFormat("#,##0.##",
                DecimalFormatSymbols.getInstance(Locale.ROOT));
        format.setRoundingMode(RoundingMode.HALF_UP);
        return format.format(value == null ? BigDecimal.ZERO : value);
    }

    private BigDecimal total(Map<String, BigDecimal> byDimension) {
        if (byDimension.isEmpty()) return null;
        BigDecimal total = BigDecimal.ZERO;
        for (BigDecimal value : byDimension.values()) total = total.add(value);
        return total;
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

    private ChapterFacts chapter(List<ChapterFacts.PageBlock> pages, List<ChapterFacts.Issue> issues,
                                 List<String> sources) {
        List<ChapterFacts.Kpi> kpis = pages.isEmpty() ? List.of() : pages.getFirst().facts().kpis();
        return new ChapterFacts(kpis, List.of(), List.of(), List.of(), issues, List.of(), List.of(),
                sources, pages);
    }

    private List<String> sources(ReportChapterComposer.Context ctx, String sheet) {
        List<String> sources = new ArrayList<>();
        sources.add("月度数据版本 " + ctx.period());
        if (sheet != null) sources.add(sheet);
        return sources;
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

    private String format(BigDecimal value) {
        return value == null ? "" : value.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
                .toPlainString();
    }

    private String previousMonth(String period) {
        return YearMonth.parse(period).minusMonths(1).toString();
    }
}
