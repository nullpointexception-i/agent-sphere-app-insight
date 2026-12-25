package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.dto.LedgerAggregate;
import com.buukle.agent.insight.module.dataset.dto.LedgerBridgeStep;
import com.buukle.agent.insight.module.dataset.dto.LedgerContribRow;
import com.buukle.agent.insight.module.dataset.dto.LedgerGroup;
import com.buukle.agent.insight.module.dataset.dto.LedgerHeatCell;
import com.buukle.agent.insight.module.dataset.dto.LedgerMilestoneRow;
import com.buukle.agent.insight.module.dataset.dto.LedgerMonthStock;
import com.buukle.agent.insight.module.dataset.dto.LedgerProductRow;
import com.buukle.agent.insight.module.dataset.dto.LedgerReleaseVO;
import com.buukle.agent.insight.module.dataset.mapper.LedgerJoinMapper;
import com.buukle.agent.insight.module.dataset.mapper.LedgerRowMapper;
import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.module.datasource.service.LedgerWorkbookImportService;
import com.buukle.agent.insight.module.metric.LedgerDrillRegistry;
import com.buukle.agent.insight.module.metric.LedgerDrillSpec;
import com.buukle.agent.insight.module.metric.LedgerFilter;
import com.buukle.agent.insight.module.metric.LedgerFilterRegistry;
import com.buukle.agent.insight.module.metric.LedgerTopicRegistry;
import com.buukle.agent.insight.module.metric.LedgerTopicSpec;
import com.buukle.agent.insight.module.metric.dto.LedgerSeriesVO;
import com.buukle.agent.insight.module.metric.dto.LedgerTopicVO;
import com.buukle.agent.insight.module.metric.dto.MetricGoalVO;
import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.mapper.MetricResultMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.HashSet;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Builds the eight topic analysis tabs with typed charts from frozen snapshots and mart rows. */
@Service
public class LedgerTopicService {

    private static final String BAR = "bar";
    private static final String DONUT = "donut";
    private static final String DUALBAR = "dualbar";
    private static final String HEATMAP = "heatmap";
    private static final String WATERFALL = "waterfall";
    private static final String CONTRIB = "contrib";
    private static final String LINE = "line";
    private static final String COMPARE = "compare";
    private static final String STACKEDBAR = "stackedbar";
    private static final String COMPOSEDONUT = "composedonut";
    private static final String OEE = "oee";
    private static final String CAPACITY = "capacity";
    private static final String PLANBAR = "planbar";
    private static final String ABNORMAL = "abnormal";
    private static final String EFFICIENCY = "efficiency";
    private static final String DUEBAR = "duebar";
    private static final String CASHBAR = "cashbar";
    private static final String BASIS_DUE = "due";
    private static final String DUE_SHEET = "到期应收回款率依据";
    private static final String DUE_MET_FIELD = "按期核销";
    private static final String DUE_MONTH = "业务月";
    private static final String CASH_FLOW_SHEET = "现金收支流水";
    private static final String OUTFLOW_FIELD = "流出_元";
    private static final String CASH_FLOW_MONTH = "期间";
    private static final String OTIF = "otif";
    private static final String PRICEDIFF = "pricediff";
    private static final String MONTHBAR = "monthbar";
    private static final String CLAIMSHARE = "claimshare";
    private static final String FPYRANK = "fpyrank";
    private static final String DEFECTBAR = "defectbar";
    private static final String RDPLAN = "rdplan";
    private static final String BASIS_TRIAL_CONV = "trialConv";
    private static final String BASIS_RD_ONTIME = "rdOtime";
    private static final String BASIS_RD_PROJECTS = "rdProjects";
    private static final String TRIAL_RATE_CODE = "TRIAL_RATE";
    private static final String RD_INPUT_SHEET = "研发项目月度投入";
    private static final String RD_PROJECT_FIELD = "研发项目编码";
    private static final String RD_INPUT_MONTH = "期间";
    private static final String RD_PROJECT_UNIT = "个";
    private static final String OTIFMONTH = "otifmonth";
    private static final String STOCKBAR = "stockbar";
    private static final String SIGN = "sign";
    private static final String BASIS_SUPPLIER_OTIF = "supplierOtif";
    private static final String BASIS_LIMITATION = "limitation";
    private static final String BASIS_PLAN = "plan";
    private static final String BASIS_BOTTLENECK = "bottleneck";
    private static final String BASIS_CLAIM_FEE = "claimFee";
    private static final String BASIS_FPY = "fpyBasis";
    private static final String BASIS_SCRAP_RATE = "scrapRate";
    private static final String BASIS_FAIL_COST = "failCost";
    private static final String BASIS_DELIVERY_OTIF = "deliveryOtif";
    private static final String BASIS_SLOW_AMOUNT = "slowAmount";
    private static final String SCRAP_RATE_CODE = "SCRAP_RATE";
    private static final String CLAIM_SHEET = "售后索赔损失依据";
    private static final String CLAIM_FEE = "原售后费";
    private static final String CLAIM_MONTH = "业务月";
    private static final String OEE_SHEET = "设备 OEE依据";
    private static final String WORK_ORDER_SHEET = "生产工单与成本";
    private static final String OEE_MONTH = "业务月";
    private static final String WORK_ORDER_MONTH = "期间";
    private static final String IDEAL_HOURS = "良品理想小时";
    private static final String PLAN_HOURS = "计划小时";
    private static final String OUTPUT_QTY = "最终合格产量_台";
    private static final String PLAN_QTY = "计划数量_台";
    private static final String CELL_KEY_SEP = "\u0000";
    private static final int DEFAULT_WINDOW = 5;
    private static final String INCREASE = "increase";
    private static final String DECREASE = "decrease";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final MetricResultMapper results;
    private final LedgerReleaseService releases;
    private final MetricDefinitionService definitions;
    private final LedgerTopicRegistry topics;
    private final LedgerRowMapper rows;
    private final LedgerJoinMapper join;
    private final LedgerOverviewService overview;
    private final MetricGoalService goals;
    private final LedgerDrillRegistry drills;
    private final LedgerFilterRegistry filters;

    public LedgerTopicService(MetricResultMapper results, LedgerReleaseService releases,
                              MetricDefinitionService definitions, LedgerTopicRegistry topics,
                              LedgerRowMapper rows, LedgerJoinMapper join, LedgerOverviewService overview,
                              MetricGoalService goals, LedgerDrillRegistry drills, LedgerFilterRegistry filters) {
        this.results = results;
        this.releases = releases;
        this.definitions = definitions;
        this.topics = topics;
        this.rows = rows;
        this.join = join;
        this.overview = overview;
        this.goals = goals;
        this.drills = drills;
        this.filters = filters;
    }

    @Transactional(readOnly = true)
    public List<LedgerTopicVO> topics(Long tenantId, String period) {
        if (tenantId == null || !StringUtils.hasText(period)) {
            throw new IllegalArgumentException("tenant and business month are required");
        }
        String pack = LedgerWorkbookImportService.LEDGER_PACK;
        Map<String, MetricDefinition> defs = new HashMap<>();
        for (MetricDefinition definition : definitions.definitions(tenantId, pack)) {
            defs.put(definition.getMetricCode(), definition);
        }
        Map<String, MetricResult> current = resultsFor(tenantId, pack, period);
        String priorPeriod = YearMonth.parse(period).minusMonths(1).toString();
        Map<String, MetricResult> prior = resultsFor(tenantId, pack, priorPeriod);
        List<LedgerTopicVO> out = new ArrayList<>();
        for (LedgerTopicSpec spec : topics.all()) {
            List<LedgerTopicVO.Kpi> kpis = buildKpis(spec.kpis(), defs, current, prior, tenantId, period);
            List<LedgerTopicVO.Kpi> minis = buildKpis(spec.minis(), defs, current, prior, tenantId, period);
            List<LedgerTopicVO.Chart> charts = new ArrayList<>();
            for (LedgerTopicSpec.Chart c : spec.charts()) {
                charts.add(buildChart(tenantId, period, priorPeriod, current, prior, defs, c));
            }
            out.add(new LedgerTopicVO(spec.key(), spec.name(), kpis, minis, charts));
        }
        return out;
    }

    /** Per-product unit material / labor / overhead as a product x component matrix. */
    private List<LedgerHeatCell> unitCostMatrix(Long tenantId, String period) {
        List<LedgerHeatCell> cells = new ArrayList<>();
        for (LedgerProductRow row : rows.productBridge(tenantId, period)) {
            if (row.qty() == null || row.qty().compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }
            cells.add(new LedgerHeatCell(row.product(), "材料", perUnit(row.material(), row.qty()), null, null));
            cells.add(new LedgerHeatCell(row.product(), "人工", perUnit(row.labor(), row.qty()), null, null));
            cells.add(new LedgerHeatCell(row.product(), "制费", perUnit(row.overhead(), row.qty()), null, null));
        }
        return cells;
    }

    /** Current values of an explicit metric code list, as named donut groups. */
    private List<LedgerGroup> composeGroups(Map<String, MetricResult> current,
                                            Map<String, MetricDefinition> defs,
                                            LedgerTopicSpec.Chart c) {
        List<LedgerGroup> groups = new ArrayList<>();
        for (String code : c.codes()) {
            MetricResult cur = current.get(code);
            MetricDefinition def = defs.get(code);
            if (cur != null && cur.getValue() != null) {
                groups.add(new LedgerGroup(def == null ? code : def.getName(), cur.getValue()));
            }
        }
        return groups;
    }

    /** Trailing published monthly values of one metric as period-labeled groups. */
    private List<LedgerGroup> lineGroups(Long tenantId, String period, LedgerTopicSpec.Chart c) {
        LedgerSeriesVO series = overview.series(tenantId, c.code());
        int window = c.window() == null ? DEFAULT_WINDOW : c.window();
        List<LedgerSeriesVO.Point> points = new ArrayList<>();
        for (LedgerSeriesVO.Point point : series.points()) {
            if (point.period().compareTo(period) <= 0) {
                points.add(point);
            }
        }
        int from = Math.max(0, points.size() - window);
        List<LedgerGroup> groups = new ArrayList<>();
        for (LedgerSeriesVO.Point point : points.subList(from, points.size())) {
            BigDecimal value = point.value();
            if (c.complement() && value != null) {
                value = BigDecimal.ONE.subtract(value);
            }
            groups.add(new LedgerGroup(point.period(), value));
        }
        return groups;
    }

    /** Actual vs formal target vs prior month for one metric, as labeled bars. */
    private List<LedgerGroup> compareGroups(Long tenantId, String period,
                                            Map<String, MetricResult> current,
                                            Map<String, MetricResult> prior,
                                            LedgerTopicSpec.Chart c) {
        List<LedgerGroup> groups = new ArrayList<>();
        MetricResult cur = current.get(c.code());
        if (cur != null && cur.getValue() != null) {
            groups.add(new LedgerGroup("签收实绩", cur.getValue()));
        }
        List<MetricGoalVO> approved = goals.approved(tenantId, c.code(), period);
        if (!approved.isEmpty() && approved.get(0).targetValue() != null) {
            groups.add(new LedgerGroup("正式目标", approved.get(0).targetValue()));
        }
        MetricResult prev = prior.get(c.code());
        if (prev != null && prev.getValue() != null) {
            groups.add(new LedgerGroup("上月", prev.getValue()));
        }
        return groups;
    }

    private List<LedgerTopicVO.Kpi> buildKpis(List<LedgerTopicSpec.Kpi> specs,
                                            Map<String, MetricDefinition> defs,
                                            Map<String, MetricResult> current,
                                            Map<String, MetricResult> prior,
                                            Long tenantId, String period) {
        List<LedgerTopicVO.Kpi> kpis = new ArrayList<>();
        for (LedgerTopicSpec.Kpi kpi : specs) {
            MetricDefinition definition = defs.get(kpi.code());
            MetricResult cur = current.get(kpi.code());
            MetricResult prev = prior.get(kpi.code());
            Basis basis = kpiBasis(tenantId, period, kpi.basis());
            if (BASIS_SUPPLIER_OTIF.equals(kpi.basis())) {
                basis = new Basis(cur == null ? null : cur.getNumerator(),
                        cur == null ? null : cur.getDenominator(), null);
            } else if (BASIS_LIMITATION.equals(kpi.basis())) {
                basis = new Basis(null, null, definition == null ? null : definition.getLimitations());
            } else if (BASIS_FPY.equals(kpi.basis())) {
                basis = new Basis(cur == null ? null : cur.getNumerator(),
                        cur == null ? null : cur.getDenominator(), null);
            } else if (BASIS_FAIL_COST.equals(kpi.basis())) {
                basis = new Basis(cur == null ? null : cur.getNumerator(), null, null);
            } else if (BASIS_SCRAP_RATE.equals(kpi.basis())) {
                MetricResult scrapRate = current.get(SCRAP_RATE_CODE);
                basis = new Basis(scrapRate == null ? null : scrapRate.getValue(), null, null);
            } else if (BASIS_DELIVERY_OTIF.equals(kpi.basis())) {
                basis = new Basis(cur == null ? null : cur.getNumerator(),
                        cur == null ? null : cur.getDenominator(), null);
            } else if (BASIS_SLOW_AMOUNT.equals(kpi.basis())) {
                basis = new Basis(cur == null ? null : cur.getNumerator(), null, null);
            } else if (BASIS_TRIAL_CONV.equals(kpi.basis())) {
                MetricResult trialRate = current.get(TRIAL_RATE_CODE);
                basis = new Basis(cur == null ? null : cur.getNumerator(),
                        cur == null ? null : cur.getDenominator(), null,
                        trialRate == null ? null : trialRate.getValue());
            } else if (BASIS_RD_ONTIME.equals(kpi.basis())) {
                basis = new Basis(cur == null ? null : cur.getNumerator(),
                        cur == null ? null : cur.getDenominator(), null);
            }
            String name = StringUtils.hasText(kpi.name()) ? kpi.name()
                    : definition == null ? kpi.code() : definition.getName();
            BigDecimal value = cur == null ? null : cur.getValue();
            String unit = definition == null ? null : definition.getUnit();
            String status = cur == null ? "NOT_EXECUTED" : cur.getStatus();
            if (BASIS_RD_PROJECTS.equals(kpi.basis())) {
                // Synthesized count of projects with input this month (no frozen metric).
                value = BigDecimal.valueOf(rows.aggregate(tenantId, RD_INPUT_SHEET,
                        RD_PROJECT_FIELD, RD_INPUT_MONTH, period, null, null, null).distinctCount());
                unit = RD_PROJECT_UNIT;
                status = "COMPUTED";
            }
            kpis.add(new LedgerTopicVO.Kpi(kpi.code(), name, value, unit, status,
                    prev == null ? null : prev.getValue(),
                    direction(definition), kpi.drill(),
                    kpi.basis(), basis.a(), basis.b(), basis.name(), basis.c()));
        }
        return kpis;
    }

    /** Extra numbers behind a KPI sub-line: ideal/plan hours, qualified/planned units, bottleneck name. */
    private Basis kpiBasis(Long tenantId, String period, String kind) {
        if (OEE.equals(kind)) {
            return new Basis(rows.aggregate(tenantId, OEE_SHEET, IDEAL_HOURS, OEE_MONTH, period,
                    null, null, null).sum(),
                    rows.aggregate(tenantId, OEE_SHEET, PLAN_HOURS, OEE_MONTH, period,
                            null, null, null).sum(), null);
        }
        if (BASIS_PLAN.equals(kind)) {
            return new Basis(rows.aggregate(tenantId, WORK_ORDER_SHEET, OUTPUT_QTY, WORK_ORDER_MONTH,
                    period, null, null, null).sum(),
                    rows.aggregate(tenantId, WORK_ORDER_SHEET, PLAN_QTY, WORK_ORDER_MONTH,
                            period, null, null, null).sum(), null);
        }
        if (BASIS_BOTTLENECK.equals(kind)) {
            return new Basis(null, null, join.bottleneckProcess(tenantId, period));
        }
        if (BASIS_DUE.equals(kind)) {
            return new Basis(rows.aggregate(tenantId, DUE_SHEET, DUE_MET_FIELD, DUE_MONTH,
                    period, null, null, null).sum(), null, null);
        }
        if (BASIS_CLAIM_FEE.equals(kind)) {
            return new Basis(rows.aggregate(tenantId, CLAIM_SHEET, CLAIM_FEE, CLAIM_MONTH,
                    period, null, null, null).sum(), null, null);
        }
        return new Basis(null, null, null);
    }

    private record Basis(BigDecimal a, BigDecimal b, String name, BigDecimal c) {
        Basis(BigDecimal a, BigDecimal b, String name) {
            this(a, b, name, null);
        }
    }

    private LedgerTopicVO.Chart buildChart(Long tenantId, String period, String priorPeriod,
                                           Map<String, MetricResult> current,
                                           Map<String, MetricResult> prior,
                                           Map<String, MetricDefinition> defs,
                                           LedgerTopicSpec.Chart c) {
        List<LedgerGroup> groups = List.of();
        List<LedgerGroup> priorGroups = List.of();
        List<LedgerHeatCell> matrix = List.of();
        List<LedgerBridgeStep> bridge = List.of();
        List<LedgerContribRow> contrib = List.of();
        List<LedgerMilestoneRow> milestones = List.of();
        List<String> groupDrills = List.of();
        switch (c.type()) {
            case BAR -> groups = rows.groupSum(tenantId, c.sheet(), c.groupField(),
                    c.valueField(), c.monthColumn(), period);
            case DONUT -> {
                groups = orderedGroups(c.countRows()
                        ? rows.groupCount(tenantId, c.sheet(), c.groupField(), c.monthColumn(), period)
                        : rows.groupSum(tenantId, c.sheet(), c.groupField(),
                                c.valueField(), c.monthColumn(), period), c.groupOrder());
                // An explicit group order curates the donut: zero-value groups drop out.
                if (c.groupOrder() != null && !c.groupOrder().isEmpty()) {
                    groups = groups.stream()
                            .filter(g -> g.value() != null && g.value().signum() != 0)
                            .toList();
                }
                groupDrills = resolveGroupDrills(c, groups);
                groups = relabelGroups(groups, c.groupLabels());
            }
            case RDPLAN -> milestones = join.rdPlanRows(tenantId, period, c.drillPrefix());
            case CLAIMSHARE -> milestones = join.customerClaimShare(tenantId, period, c.drillPrefix());
            case FPYRANK -> milestones = join.productFpyRows(tenantId, period, c.drillPrefix());
            case DEFECTBAR -> groups = rows.groupSum(tenantId, c.sheet(), c.groupField(),
                    c.valueField(), c.monthColumn(), period);
            case OTIF -> milestones = join.supplierOtifRows(tenantId, period, c.drillPrefix());
            case PRICEDIFF -> milestones = join.supplierPriceDiffRows(tenantId, period, c.drillPrefix());
            case MONTHBAR -> groups = lineGroups(tenantId, period, c);
            case OTIFMONTH -> milestones = monthlyOtifRows(tenantId, period, c);
            case STOCKBAR -> {
                List<LedgerMonthStock> stats = join.monthlyStock(tenantId, trailingMonths(period, c.window()));
                List<LedgerGroup> inv = new ArrayList<>();
                List<LedgerGroup> slow = new ArrayList<>();
                for (LedgerMonthStock s : stats) {
                    inv.add(new LedgerGroup(s.month(), s.inventory()));
                    slow.add(new LedgerGroup(s.month(), s.slow()));
                }
                groups = inv;
                priorGroups = slow;
            }
            case SIGN -> milestones = join.signRows(tenantId, period, c.drillPrefix());
            case DUALBAR -> {
                if (c.joinCustomer()) {
                    groups = rows.customerRevenue(tenantId, period);
                    priorGroups = rows.customerRevenue(tenantId, priorPeriod);
                } else {
                    groups = rows.groupSum(tenantId, c.sheet(), c.groupField(), c.valueField(),
                            c.monthColumn(), period);
                    priorGroups = rows.groupSum(tenantId, c.sheet(), c.groupField(), c.valueField(),
                            c.monthColumn(), priorPeriod);
                }
            }
            case HEATMAP -> matrix = rows.customerProductMargin(tenantId, period);
            case WATERFALL -> bridge = marginBridge(tenantId, period, priorPeriod);
            case CONTRIB -> contrib = rows.customerContribution(tenantId, period);
            case LINE -> groups = lineGroups(tenantId, period, c);
            case COMPARE -> groups = compareGroups(tenantId, period, current, prior, c);
            case STACKEDBAR -> matrix = unitCostMatrix(tenantId, period);
            case COMPOSEDONUT -> groups = composeGroups(current, defs, c);
            case OEE -> milestones = join.oeeRows(tenantId, period, c.drillPrefix());
            case CAPACITY -> milestones = join.capacityRows(tenantId, period, c.drillPrefix());
            case EFFICIENCY -> milestones = join.efficiencyRows(tenantId, period, c.drillPrefix());
            case ABNORMAL -> matrix = abnormalMatrix(tenantId, period, c);
            case PLANBAR, DUEBAR -> {
                groups = sortedByName(rows.groupSum(tenantId, c.sheet(), c.groupField(),
                        c.valueField(), c.monthColumn(), period));
                priorGroups = sortedByName(rows.groupSum(tenantId, c.sheet(), c.groupField(),
                        c.numField(), c.monthColumn(), period));
            }
            case CASHBAR -> {
                groups = lineGroups(tenantId, period, c);
                List<LedgerGroup> outflow = new ArrayList<>();
                for (LedgerGroup g : groups) {
                    outflow.add(new LedgerGroup(g.name(),
                            rows.aggregate(tenantId, CASH_FLOW_SHEET, OUTFLOW_FIELD,
                                    CASH_FLOW_MONTH, g.name(), null, null, null).sum()));
                }
                priorGroups = outflow;
            }
            default -> { }
        }
        return new LedgerTopicVO.Chart(c.type(), c.title(), c.drill(), c.drillPrefix(),
                groups, priorGroups, matrix, bridge, contrib, milestones, c.note(), groupDrills, c.unit(),
                c.colors(), c.wide());
    }

    /**
     * Per-group drill keys for donut legends: a named drill spec whose sheet matches the chart
     * and whose row filter pins the grouped column to the group value (inline or named filter).
     */
    private List<String> resolveGroupDrills(LedgerTopicSpec.Chart c, List<LedgerGroup> groups) {
        List<String> keys = new ArrayList<>();
        for (LedgerGroup group : groups) {
            String key = null;
            for (LedgerDrillSpec spec : drills.all().values()) {
                if (!c.sheet().equals(spec.sheet())) {
                    continue;
                }
                String column = spec.filterColumn();
                String value = spec.filterValue();
                if (!StringUtils.hasText(column) && StringUtils.hasText(spec.filter())) {
                    LedgerFilter filter = filters.get(spec.filter());
                    column = filter == null ? null : filter.column();
                    value = filter == null ? null : filter.value();
                }
                if (c.groupField().equals(column) && group.name().equals(value)) {
                    key = spec.key();
                    break;
                }
            }
            keys.add(key);
        }
        return keys;
    }

    /** Reorder groups to an explicit name order when declared (donut legend/slice order). */
    /** Rename donut group labels for display (raw keys still drive drills/order). */
    private static List<LedgerGroup> relabelGroups(List<LedgerGroup> groups, Map<String, String> labels) {
        if (labels == null || labels.isEmpty()) {
            return groups;
        }
        List<LedgerGroup> out = new ArrayList<>();
        for (LedgerGroup group : groups) {
            String label = labels.get(group.name());
            out.add(label == null ? group : new LedgerGroup(label, group.value()));
        }
        return out;
    }

    private static List<LedgerGroup> orderedGroups(List<LedgerGroup> groups, List<String> order) {
        if (order == null || order.isEmpty()) {
            return groups;
        }
        List<LedgerGroup> out = new ArrayList<>();
        for (String name : order) {
            for (LedgerGroup group : groups) {
                if (group.name().equals(name)) {
                    out.add(group);
                }
            }
        }
        for (LedgerGroup group : groups) {
            if (!out.contains(group)) {
                out.add(group);
            }
        }
        return out;
    }

    /** The trailing {@code window} business months ending at the selected period, ascending. */
    private static List<String> trailingMonths(String period, Integer window) {
        int count = window == null ? DEFAULT_WINDOW : window;
        YearMonth end = YearMonth.parse(period);
        List<String> months = new ArrayList<>();
        for (int i = count - 1; i >= 0; i--) {
            months.add(end.minusMonths(i).toString());
        }
        return months;
    }

    /** Per-promise-month on-time-in-full line counts as bar-list milestones; drill = prefix-index. */
    private List<LedgerMilestoneRow> monthlyOtifRows(Long tenantId, String period, LedgerTopicSpec.Chart c) {
        List<String> months = trailingMonths(period, c.window());
        List<LedgerMilestoneRow> rows = new ArrayList<>();
        for (int i = 0; i < months.size(); i++) {
            LedgerAggregate agg = join.dueLineOtif(tenantId, months.get(i));
            long due = agg.rowCount();
            BigDecimal met = agg.sum();
            BigDecimal rate = due > 0
                    ? met.divide(BigDecimal.valueOf(due), 6, RoundingMode.HALF_UP) : null;
            rows.add(new LedgerMilestoneRow(c.drillPrefix() + "-" + i, months.get(i),
                    met, BigDecimal.valueOf(due), null, rate));
        }
        return rows;
    }

    private static List<LedgerGroup> sortedByName(List<LedgerGroup> groups) {
        List<LedgerGroup> sorted = new ArrayList<>(groups);
        sorted.sort(Comparator.comparing(LedgerGroup::name));
        return sorted;
    }

    /**
     * Line x abnormal-type hours matrix: zero-filled over the configured column order,
     * short column labels applied, and a per-line total column appended.
     */
    private List<LedgerHeatCell> abnormalMatrix(Long tenantId, String period, LedgerTopicSpec.Chart c) {
        List<LedgerHeatCell> raw = join.abnormalMatrix(tenantId, period);
        Map<String, BigDecimal> sums = new HashMap<>();
        Set<String> rowOrder = new LinkedHashSet<>();
        for (LedgerHeatCell cell : raw) {
            sums.put(cell.rowKey() + CELL_KEY_SEP + cell.colKey(), cell.value());
            rowOrder.add(cell.rowKey());
        }
        Map<String, String> labels = c.colLabels() == null ? new LinkedHashMap<>() : c.colLabels();
        List<String> cols = labels.isEmpty()
                ? raw.stream().map(LedgerHeatCell::colKey).distinct().toList()
                : new ArrayList<>(labels.keySet());
        List<LedgerHeatCell> out = new ArrayList<>();
        for (String row : rowOrder) {
            BigDecimal total = BigDecimal.ZERO;
            for (String col : cols) {
                BigDecimal value = sums.getOrDefault(row + CELL_KEY_SEP + col, BigDecimal.ZERO);
                total = total.add(value);
                out.add(new LedgerHeatCell(row, col, value, null, labels.get(col)));
            }
            if (StringUtils.hasText(c.totalLabel())) {
                out.add(new LedgerHeatCell(row, c.totalLabel(), total, null, c.totalLabel()));
            }
        }
        return out;
    }

    /**
     * Margin bridge: prior gross profit -> quantity / price / entry-exit / material / labor /
     * overhead -> current gross profit. Quantity uses prior price, price uses current quantity;
     * cost factors cover common products only so entry-exit carries new/exited full margin.
     */
    private List<LedgerBridgeStep> marginBridge(Long tenantId, String period, String priorPeriod) {
        Map<String, LedgerProductRow> cur = byProduct(rows.productBridge(tenantId, period));
        Map<String, LedgerProductRow> prev = byProduct(rows.productBridge(tenantId, priorPeriod));
        BigDecimal priorGm = totalMargin(prev);
        BigDecimal curGm = totalMargin(cur);
        BigDecimal qtyEffect = BigDecimal.ZERO;
        BigDecimal priceEffect = BigDecimal.ZERO;
        BigDecimal entryExit = BigDecimal.ZERO;
        BigDecimal material = BigDecimal.ZERO;
        BigDecimal labor = BigDecimal.ZERO;
        BigDecimal overhead = BigDecimal.ZERO;
        Set<String> common = new HashSet<>(cur.keySet());
        common.retainAll(prev.keySet());
        for (String product : common) {
            LedgerProductRow c = cur.get(product);
            LedgerProductRow p = prev.get(product);
            BigDecimal priorPrice = perUnit(p.revenue(), p.qty());
            BigDecimal curPrice = perUnit(c.revenue(), c.qty());
            qtyEffect = qtyEffect.add(c.qty().subtract(p.qty()).multiply(priorPrice));
            priceEffect = priceEffect.add(curPrice.subtract(priorPrice).multiply(c.qty()));
            material = material.subtract(c.material().subtract(p.material()));
            labor = labor.subtract(c.labor().subtract(p.labor()));
            overhead = overhead.subtract(c.overhead().subtract(p.overhead()));
        }
        for (String product : cur.keySet()) {
            if (!prev.containsKey(product)) {
                entryExit = entryExit.add(margin(cur.get(product)));
            }
        }
        for (String product : prev.keySet()) {
            if (!cur.containsKey(product)) {
                entryExit = entryExit.subtract(margin(prev.get(product)));
            }
        }
        List<LedgerBridgeStep> steps = new ArrayList<>();
        steps.add(new LedgerBridgeStep("上期毛利", priorGm, "start"));
        steps.add(step("签收量", qtyEffect));
        steps.add(step("销售单价", priceEffect));
        steps.add(step("新增/退出", entryExit));
        steps.add(step("材料", material));
        steps.add(step("人工", labor));
        steps.add(step("制造费用", overhead));
        steps.add(new LedgerBridgeStep("本期毛利", curGm, "end"));
        return steps;
    }

    private static LedgerBridgeStep step(String label, BigDecimal value) {
        return new LedgerBridgeStep(label, value, value.compareTo(BigDecimal.ZERO) >= 0 ? INCREASE : DECREASE);
    }

    private static Map<String, LedgerProductRow> byProduct(List<LedgerProductRow> list) {
        Map<String, LedgerProductRow> map = new HashMap<>();
        for (LedgerProductRow row : list) {
            map.put(row.product(), row);
        }
        return map;
    }

    private static BigDecimal margin(LedgerProductRow row) {
        return row.revenue().subtract(row.material()).subtract(row.labor()).subtract(row.overhead());
    }

    private static BigDecimal totalMargin(Map<String, LedgerProductRow> map) {
        BigDecimal total = BigDecimal.ZERO;
        for (LedgerProductRow row : map.values()) {
            total = total.add(margin(row));
        }
        return total;
    }

    private static BigDecimal perUnit(BigDecimal revenue, BigDecimal qty) {
        if (qty == null || qty.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO;
        }
        return revenue.divide(qty, 6, RoundingMode.HALF_UP);
    }

    private Map<String, MetricResult> resultsFor(Long tenantId, String pack, String period) {
        LedgerReleaseVO release = releases.review(tenantId, period).current();
        Map<String, MetricResult> map = new HashMap<>();
        if (release == null) {
            return map;
        }
        List<MetricResult> list = results.selectList(Wrappers.<MetricResult>lambdaQuery()
                .eq(MetricResult::getTenantId, tenantId).eq(MetricResult::getPackCode, pack)
                .eq(MetricResult::getDatasetVersionId, release.datasetVersionId())
                .eq(MetricResult::getPeriod, period).eq(MetricResult::getScopeType, "ALL")
                .isNull(MetricResult::getScopeKey).eq(MetricResult::getDeleteFlag, false)
                .orderByDesc(MetricResult::getId));
        for (MetricResult result : list) {
            map.putIfAbsent(result.getMetricCode(), result);
        }
        return map;
    }

    private static String direction(MetricDefinition definition) {
        if (definition == null || !StringUtils.hasText(definition.getTags())) {
            return "";
        }
        try {
            List<String> tags = JSON.readValue(definition.getTags(), new TypeReference<>() {});
            return tags.size() > 1 ? tags.get(1) : "";
        } catch (Exception e) {
            return "";
        }
    }
}
