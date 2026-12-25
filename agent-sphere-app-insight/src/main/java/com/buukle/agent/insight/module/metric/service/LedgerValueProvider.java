package com.buukle.agent.insight.module.metric.service;

import com.buukle.agent.insight.module.dataset.dto.LedgerAggregate;
import com.buukle.agent.insight.module.dataset.mapper.LedgerJoinMapper;
import com.buukle.agent.insight.module.dataset.mapper.LedgerRowMapper;
import com.buukle.agent.insight.module.metric.LedgerFilter;
import com.buukle.agent.insight.module.metric.LedgerFilterRegistry;
import com.buukle.agent.insight.module.metric.dto.MetricGoalVO;
import com.buukle.agent.insight.pack.PackManifest;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Evaluates ledger metric formulas against the published mart rows for one business month.
 *
 * <p>Aggregations read the published versions of a sheet and attribute rows to the selected
 * month by a month or ISO-date column. Named filters come from the pack filter registry;
 * {@code metric(CODE)} resolves to values already computed in dependency order.</p>
 */
public class LedgerValueProvider implements MetricFormulaEngine.MetricValueProvider {

    /** First covered month; its opening inventory is zero by explicit pack convention. */
    private static final String FIRST_MONTH = "2026-06";
    private static final int MONTHS_PER_QUARTER = 3;

    private final Long tenantId;
    private final String period;
    private final PackManifest manifest;
    private final LedgerFilterRegistry filters;
    private final LedgerRowMapper rows;
    private final LedgerJoinMapper join;
    private final MetricGoalService goals;
    private final Map<String, BigDecimal> computed;
    private BigDecimal lastNumerator;
    private BigDecimal lastDenominator;

    public LedgerValueProvider(Long tenantId, String period, PackManifest manifest,
                               LedgerFilterRegistry filters, LedgerRowMapper rows, LedgerJoinMapper join,
                               MetricGoalService goals, Map<String, BigDecimal> computed) {
        this.tenantId = tenantId;
        this.period = period;
        this.manifest = manifest;
        this.filters = filters;
        this.rows = rows;
        this.join = join;
        this.goals = goals;
        this.computed = computed;
    }

    @Override
    public BigDecimal sum(String field) {
        return null;
    }

    @Override
    public void ratioOperands(BigDecimal numerator, BigDecimal denominator) {
        this.lastNumerator = numerator;
        this.lastDenominator = denominator;
    }

    public BigDecimal lastNumerator() {
        return lastNumerator;
    }

    public BigDecimal lastDenominator() {
        return lastDenominator;
    }

    @Override
    public BigDecimal metric(String code) {
        return computed.get(code);
    }

    @Override
    public BigDecimal target(String code) {
        List<MetricGoalVO> approved = goals.approved(tenantId, code, period);
        BigDecimal value = null;
        for (MetricGoalVO goal : approved) {
            if (goal.targetValue() == null) {
                continue;
            }
            if (value == null) {
                value = goal.targetValue();
            } else if (value.compareTo(goal.targetValue()) != 0) {
                return null;
            }
        }
        return value;
    }

    @Override
    public BigDecimal daysInMonth() {
        return BigDecimal.valueOf(YearMonth.parse(period).lengthOfMonth());
    }

    @Override
    public BigDecimal ledgerSum(String table, String field, String monthColumn, String filter) {
        LedgerAggregate aggregate = aggregate(table, field, monthColumn, filter, period);
        return aggregate.rowCount() == 0 ? null : aggregate.sum();
    }

    @Override
    public BigDecimal ledgerCount(String table, String field, String monthColumn,
                                  String filter, boolean distinct) {
        LedgerAggregate aggregate = aggregate(table, field, monthColumn, filter, period);
        if (distinct) {
            return BigDecimal.valueOf(aggregate.distinctCount() == null ? 0 : aggregate.distinctCount());
        }
        return BigDecimal.valueOf(aggregate.rowCount());
    }

    @Override
    public BigDecimal ledgerMaxRatio(String table, String numField, String denField, String monthColumn) {
        PackManifest.DatasetBinding binding = binding(table);
        return rows.maxRatio(tenantId, binding.sheetName(), numField, denField,
                monthColumn(binding, monthColumn), period);
    }

    @Override
    public BigDecimal ledgerSnapshot(String table, String field, String monthColumn) {
        return ledgerSum(table, field, monthColumn, null);
    }

    @Override
    public BigDecimal ledgerOpening(String table, String field, String monthColumn) {
        if (FIRST_MONTH.equals(period)) {
            return BigDecimal.ZERO;
        }
        String prior = YearMonth.parse(period).minusMonths(1).toString();
        LedgerAggregate aggregate = aggregate(table, field, monthColumn, null, prior);
        return aggregate.rowCount() == 0 ? null : aggregate.sum();
    }

    @Override
    public BigDecimal ledgerQtd(String table, String field, String monthColumn) {
        YearMonth current = YearMonth.parse(period);
        int startMonth = ((current.getMonthValue() - 1) / MONTHS_PER_QUARTER) * MONTHS_PER_QUARTER + 1;
        YearMonth start = YearMonth.of(current.getYear(), startMonth);
        List<String> months = new ArrayList<>();
        for (YearMonth month = start; !month.isAfter(current); month = month.plusMonths(1)) {
            months.add(month.toString());
        }
        PackManifest.DatasetBinding binding = binding(table);
        LedgerAggregate aggregate = rows.aggregateMonths(tenantId, binding.sheetName(), field,
                monthColumn(binding, monthColumn), months, null, null, null);
        return aggregate.rowCount() == 0 ? null : aggregate.sum();
    }

    @Override
    public BigDecimal ledgerDistinctSignedOrders() {
        Long count = join.distinctSignedOrders(tenantId, period);
        return count == null ? null : BigDecimal.valueOf(count);
    }

    @Override
    public BigDecimal ledgerReworkLabor() {
        return join.reworkLabor(tenantId, period);
    }

    @Override
    public BigDecimal ledgerDueLineOtif() {
        return ratio(join.dueLineOtif(tenantId, period));
    }

    @Override
    public BigDecimal ledgerSignOtd() {
        return ratio(join.signOtd(tenantId, period));
    }

    @Override
    public BigDecimal ledgerDueOrderOtif() {
        return ratio(join.dueOrderOtif(tenantId, period));
    }

    @Override
    public BigDecimal ledgerOverdueUnsignedQty() {
        String monthEnd = YearMonth.parse(period).atEndOfMonth().toString();
        return join.overdueUnsignedQty(tenantId, period, monthEnd);
    }

    private BigDecimal ratio(LedgerAggregate aggregate) {
        if (aggregate == null || aggregate.rowCount() == 0 || aggregate.sum() == null) {
            return null;
        }
        // Record met/total operands so snapshots can drive tick visualizations.
        ratioOperands(aggregate.sum(), BigDecimal.valueOf(aggregate.rowCount()));
        return aggregate.sum().divide(BigDecimal.valueOf(aggregate.rowCount()), 6, RoundingMode.HALF_UP);
    }

    private LedgerAggregate aggregate(String table, String field, String monthColumn,
                                      String filterName, String month) {
        PackManifest.DatasetBinding binding = binding(table);
        LedgerFilter filter = filters.get(filterName);
        return rows.aggregate(tenantId, binding.sheetName(), field, monthColumn(binding, monthColumn),
                month, filter == null ? null : filter.column(),
                filter == null ? null : filter.op(),
                filter == null ? null : filter.value());
    }

    private PackManifest.DatasetBinding binding(String table) {
        return manifest.datasets().stream()
                .filter(item -> item.objectType().equals(table))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("unknown ledger table: " + table));
    }

    private static String monthColumn(PackManifest.DatasetBinding binding, String explicit) {
        if (StringUtils.hasText(explicit)) {
            return explicit;
        }
        if (StringUtils.hasText(binding.periodField())) {
            return binding.periodField();
        }
        return binding.dateField();
    }
}
