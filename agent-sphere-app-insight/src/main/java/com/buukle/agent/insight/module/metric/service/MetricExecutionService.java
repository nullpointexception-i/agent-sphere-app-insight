package com.buukle.agent.insight.module.metric.service;

import com.buukle.agent.insight.module.dataset.dto.CostComponents;
import com.buukle.agent.insight.module.dataset.dto.BudgetTargetRow;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.ExpenseCategory;
import com.buukle.agent.insight.module.dataset.dto.FieldMappingVO;
import com.buukle.agent.insight.module.dataset.dto.FulfillmentFields;
import com.buukle.agent.insight.module.dataset.dto.PaidSalesSummary;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.dataset.service.ExpenseService;
import com.buukle.agent.insight.module.dataset.service.FieldMappingService;
import com.buukle.agent.insight.module.dataset.service.FulfillmentService;
import com.buukle.agent.insight.module.dataset.service.ManufacturingCostService;
import com.buukle.agent.insight.module.dataset.service.MonthlyReleaseService;
import com.buukle.agent.insight.module.dataset.service.PaidSalesService;
import com.buukle.agent.insight.module.datasource.dto.ImportSourceVO;
import com.buukle.agent.insight.module.metric.dto.MetricBasis;
import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Executes a pack metric against one dataset version and stores the result snapshot. */
@Service
public class MetricExecutionService {

    private static final String OPERATING_PROFIT = "OPERATING_PROFIT";
    private static final String KIND_LEGACY = "LEGACY";
    static final Set<String> COST_METRICS = Set.of("DIRECT_COST", "GROSS_MARGIN", OPERATING_PROFIT);
    static final Set<String> EXPENSE_METRICS = Set.of("VARIABLE_COST", "EXPENSE_RATE", OPERATING_PROFIT);
    private static final Set<String> FULFILLMENT_METRICS = Set.of("INVENTORY_TURNOVER_DAYS", "PICKING_ACCURACY");
    private static final Set<String> ATTAINMENT_METRICS = Set.of(
            "SALES_REVENUE_ATTAINMENT", "OPERATING_PROFIT_ATTAINMENT");
    private static final String BUDGET_MISSING = "BUDGET_MISSING";
    private static final String BUDGET_TARGET_MISSING = "BUDGET_TARGET_MISSING";
    private static final String BUDGET_TARGET_CONFLICT = "BUDGET_TARGET_CONFLICT";
    private static final String BUDGET_TARGET_NON_POSITIVE = "BUDGET_TARGET_NON_POSITIVE";
    private static final String MONTH_DAYS = "month_days";
    private static final String AVERAGE_INVENTORY = "average_inventory";
    private static final Set<String> EXPLICIT_VERSION_METRICS = Set.of("REPURCHASE_RATE", "SKU_AVG_CONTRIBUTION");
    private static final String PAYMENT_STATUS_FIELD = "payment_status";
    private static final String ORDER_NO = "order_no";
    private static final String USER_ID = "user_id";
    private static final String PRODUCT_CODE = "product_code";
    private static final String GROSS_GMV = "gross_gmv";
    private static final String REFUND_AMOUNT = "refund_amount";
    private static final String PAID_ROWS = "paidRows";
    private static final String REPEAT_BUYERS = "countRepeatBuyers()";
    private static final List<String> PAID_STATUSES = PaidSalesService.PAID_STATUSES;

    private final MetricDefinitionService definitionService;
    private final MetricResultService resultService;
    private final FieldMappingService fieldMappingService;
    private final DatasetRowMapper datasetRowMapper;
    private final DatasetService datasetService;
    private final PaidSalesService paidSales;
    private final ManufacturingCostService manufacturingCosts;
    private final ExpenseService expenses;
    private final FulfillmentService fulfillment;
    private final MetricFormulaEngine formulaEngine = new MetricFormulaEngine();

    public MetricExecutionService(MetricDefinitionService definitionService,
                                  MetricResultService resultService,
                                  FieldMappingService fieldMappingService,
                                  DatasetRowMapper datasetRowMapper,
                                  DatasetService datasetService, PaidSalesService paidSales,
                                  ManufacturingCostService manufacturingCosts, ExpenseService expenses,
                                  FulfillmentService fulfillment) {
        this.expenses = expenses;
        this.fulfillment = fulfillment;
        this.manufacturingCosts = manufacturingCosts;
        this.paidSales = paidSales;
        this.definitionService = definitionService;
        this.resultService = resultService;
        this.fieldMappingService = fieldMappingService;
        this.datasetRowMapper = datasetRowMapper;
        this.datasetService = datasetService;
    }

    @Transactional
    public MetricResult execute(Long tenantId, String packCode, String metricCode,
                                Long datasetVersionId, String period) {
        if (tenantId == null || !StringUtils.hasText(packCode)
                || !StringUtils.hasText(metricCode) || datasetVersionId == null) {
            throw new IllegalArgumentException(
                    "tenant, packCode, metricCode and datasetVersionId are required");
        }
        MetricDefinition definition = definitionService.require(
                tenantId, packCode, metricCode, null);
        requireCurrentDefinition(definition);
        DatasetVersionVO version = datasetService.version(datasetVersionId, tenantId);
        MetricResult result = evaluate(tenantId, packCode, definition, version, period);
        return resultService.save(result);
    }

    /** A confirmed month never falls through to a previously published standalone sheet. */
    @Transactional
    public MetricResult executeAuto(Long tenantId, String packCode, String metricCode,
                                    String period) {
        if (tenantId == null || !StringUtils.hasText(packCode)
                || !StringUtils.hasText(metricCode)) {
            throw new IllegalArgumentException("tenant, packCode and metricCode are required");
        }
        MetricDefinition definition = definitionService.require(
                tenantId, packCode, metricCode, null);
        requireCurrentDefinition(definition);
        var released = datasetService.currentRelease(tenantId, period);
        if ((requiresPackFormula(metricCode) || EXPLICIT_VERSION_METRICS.contains(metricCode))
                && (!StringUtils.hasText(period) || released == null)) {
            throw new IllegalArgumentException("select a confirmed monthly release before execution");
        }
        if (released != null) {
            return resultService.save(evaluate(tenantId, packCode, definition, released, period));
        }
        for (DatasetVersionVO version : datasetService.versions(tenantId, null)) {
            if (!DatasetService.STATUS_PUBLISHED.equals(version.status()) || version.asOf() == null
                    || (StringUtils.hasText(period) && !period.trim().equals(version.businessMonth()))) {
                continue;
            }
            MetricResult result = evaluate(tenantId, packCode, definition, version, period);
            if (result.getValue() != null) {
                return resultService.save(result);
            }
        }
        throw new IllegalArgumentException("no dataset version can compute metric: " + metricCode);
    }

    private static void requireCurrentDefinition(MetricDefinition definition) {
        if (definition != null && KIND_LEGACY.equalsIgnoreCase(definition.getKind())) {
            throw new IllegalArgumentException(
                    "legacy metric cannot be used for new calculations; select a current metric");
        }
    }

    private static boolean requiresPackFormula(String code) {
        return COST_METRICS.contains(code) || EXPENSE_METRICS.contains(code) || FULFILLMENT_METRICS.contains(code)
                || ATTAINMENT_METRICS.contains(code);
    }

    private MetricResult evaluate(Long tenantId, String packCode, MetricDefinition definition,
                                  DatasetVersionVO version, String period) {
        DatasetService.requirePublishedMonth(version, period);
        datasetService.requireReleaseIdentity(tenantId, version);
        Provider provider = new Provider(tenantId, packCode, version, definition.getMetricCode());
        BigDecimal value = provider.evaluate(definition);

        MetricResult result = new MetricResult();
        result.setTenantId(tenantId);
        result.setPackCode(packCode);
        result.setMetricCode(definition.getMetricCode());
        result.setMetricVersion(definition.getVersion());
        result.setDatasetVersionId(version.id());
        result.setPeriod(version.businessMonth());
        result.setAsOf(version.asOf());
        result.setScopeType(MetricResultService.SCOPE_ALL);
        MetricBasis basis = provider.basis();
        result.setSourceRef(basis.encode());
        if (value == null) {
            result.setStatus(basis.missingInputs().isEmpty()
                    ? MetricResultStatus.NOT_CALCULABLE.name() : MetricResultStatus.MISSING_INPUT.name());
        }
        result.setNumerator(provider.numerator);
        result.setDenominator(provider.denominator);
        result.setUnit(definition.getUnit());
        result.setFormulaSnapshot(definition.getFormula());
        result.setValue(value);
        return result;
    }

    private final class Provider implements MetricFormulaEngine.MetricValueProvider {

        private final Long tenantId;
        private final String packCode;
        private final DatasetVersionVO version;
        private PaidSalesSummary sales;
        private Map<String, BigDecimal> expenseAmounts;
        private List<BudgetTargetRow> budgetTargets;
        private String basisReason;
        private final Map<String, Long> owners = new HashMap<>();
        private final Map<Long, Map<String, String>> columnsByVersion = new HashMap<>();
        private final Set<Long> usedVersions = new LinkedHashSet<>();
        private final Map<String, BigDecimal> inputs = new HashMap<>();
        private final Set<String> visiting;
        private BigDecimal numerator;
        private BigDecimal denominator;

        @Override
        public void ratioOperands(BigDecimal numerator, BigDecimal denominator) {
            if (visiting.size() == 1) {
                this.numerator = numerator;
                this.denominator = denominator;
            }
        }

        private Long salesId;
        private Long budgetId;

        private Provider(Long tenantId, String packCode, DatasetVersionVO version, String rootMetricCode) {
            this.tenantId = tenantId;
            this.packCode = packCode;
            this.version = version;
            if (version.sources().isEmpty()) {
                register(version.id());
                salesId = version.id();
            } else {
                for (var source : version.sources()) {
                    register(source.id());
                    if (MonthlyReleaseService.SALES.equals(source.tableType())) salesId = source.id();
                    if (MonthlyReleaseService.BUDGET.equals(source.tableType())) budgetId = source.id();
                }
            }
            this.visiting = new LinkedHashSet<>();
            this.visiting.add(rootMetricCode);
        }

        private BigDecimal evaluate(MetricDefinition definition) {
            if (visiting.stream().anyMatch(MetricExecutionService::requiresPackFormula)) {
                if (version.sources().isEmpty()) {
                    throw new IllegalArgumentException("select a confirmed monthly release before execution");
                }
                definitionService.requirePackFormula(definition);
            }
            return formulaEngine.evaluate(definition.getFormula(), this);
        }

        private void register(Long id) {
            var columns = columns(id);
            columnsByVersion.put(id, columns);
            for (String field : columns.keySet()) {
                // A dimension shared by different tables is not an unqualified measure.
                if (owners.containsKey(field)) owners.put(field, null);
                else owners.put(field, id);
            }
        }

        private Map<String, String> sourceColumns(Long id) {
            if (id == null) return java.util.Collections.emptyMap();
            usedVersions.add(id);
            return columnsByVersion.get(id);
        }

        private MetricBasis basis() {
            if (version.sources().isEmpty()) return new MetricBasis(version.rowCount(), inputs);
            Map<String, Long> selected = new HashMap<>();
            ImportSourceVO primarySource = null;
            long count = 0;
            for (var source : version.sources()) {
                selected.put(source.tableType(), source.id());
                if (usedVersions.contains(source.id())) {
                    count += source.rowCount();
                    if (source.id().equals(salesId) || usedVersions.size() == 1
                            || MonthlyReleaseService.INVENTORY.equals(source.tableType()) && primarySource == null) {
                        primarySource = new ImportSourceVO(source.fileName(), source.sheetName());
                    }
                }
            }
            return new MetricBasis(count, inputs, selected, primarySource, basisReason);
        }

        private BigDecimal costComponent(String field) {
            var source = ManufacturingCostService.source(version);
            if (source == null) {
                inputs.put(MonthlyReleaseService.COST, null);
                return null;
            }
            if (!inputs.containsKey(field)) {
                var columns = sourceColumns(source.id());
                var totals = manufacturingCosts.summarize(tenantId, version);
                for (String component : CostComponents.FIELDS) {
                    inputs.put(component, totals != null && component.equals(columns.get(component))
                            ? totals.amount(component) : null);
                }
            }
            return inputs.get(field);
        }

        private BigDecimal expenseComponent(String field) {
            var source = ExpenseService.source(version, MonthlyReleaseService.EXPENSE);
            if (expenseAmounts == null) {
                expenseAmounts = expenses.amounts(tenantId, version, MonthlyReleaseService.EXPENSE);
                if (source != null) usedVersions.add(source.id());
                // The optional cross-check is evidence only. Its absence must not create a missing operand.
                var service = expenses.amounts(tenantId, version, MonthlyReleaseService.AFTER_SALES)
                        .get(ExpenseCategory.SERVICE_FEE);
                if (service != null) {
                    inputs.put(ExpenseCategory.SERVICE_FEE, service);
                    var booked = expenseAmounts.get(ExpenseCategory.AFTER_SALES);
                    if (booked != null) inputs.put(ExpenseCategory.DIFFERENCE, booked.subtract(service));
                }
            }
            if (source == null) {
                inputs.put(MonthlyReleaseService.EXPENSE, null);
                return null;
            }
            var amount = expenseAmounts.get(field);
            inputs.put(field, amount);
            return amount;
        }

        @Override
        public BigDecimal daysInMonth() {
            BigDecimal days = BigDecimal.valueOf(version.asOf().lengthOfMonth());
            inputs.put(MONTH_DAYS, days);
            return days;
        }

        private BigDecimal fulfillmentSum(String field, String table, List<String> fields) {
            if (inputs.containsKey(field)) return inputs.get(field);
            var source = version.sources().stream().filter(item -> table.equals(item.tableType()))
                    .findFirst().orElse(null);
            if (source == null) {
                inputs.put(table, null);
                return null;
            }
            var columns = sourceColumns(source.id());
            var totals = fulfillment.summarize(tenantId, version, source);
            for (String key : fields) {
                inputs.put(key, totals != null && key.equals(columns.get(key)) ? totals.value(key) : null);
            }
            if (MonthlyReleaseService.INVENTORY.equals(table)) {
                var opening = inputs.get(FulfillmentFields.OPENING);
                var closing = inputs.get(FulfillmentFields.CLOSING);
                if (opening != null && closing != null) {
                    inputs.put(AVERAGE_INVENTORY, opening.add(closing).divide(BigDecimal.TWO));
                }
            }
            return inputs.get(field);
        }

        @Override
        public BigDecimal sum(String field) {
            if (visiting.stream().anyMatch(EXPENSE_METRICS::contains)
                    && (ExpenseCategory.VARIABLE.contains(field) || ExpenseCategory.MANAGEMENT.equals(field))) {
                return expenseComponent(field);
            }
            if (FulfillmentFields.BALANCES.contains(field)) {
                return fulfillmentSum(field, MonthlyReleaseService.INVENTORY, FulfillmentFields.BALANCES);
            }
            if (FulfillmentFields.COUNTS.contains(field)) {
                return fulfillmentSum(field, MonthlyReleaseService.PICKING, FulfillmentFields.COUNTS);
            }
            if (!version.sources().isEmpty() && CostComponents.FIELDS.contains(field)) {
                return costComponent(field);
            }
            Long datasetVersionId = owners.get(field);
            var physicalColumns = sourceColumns(datasetVersionId);
            String physical = physicalColumns.get(field);
            BigDecimal amount = physical == null ? null : datasetRowMapper.sumField(physical, datasetVersionId);
            inputs.put(field, amount);
            return amount;
        }

        private boolean missingSales() {
            if (salesId != null) return false;
            inputs.put(MonthlyReleaseService.SALES, null);
            return true;
        }

        @Override
        public BigDecimal sumPaid(String field) {
            if (missingSales()) return null;
            Long datasetVersionId = salesId;
            var physicalColumns = sourceColumns(datasetVersionId);
            String physical = physicalColumns.get(field);
            String payment = physicalColumns.get(PAYMENT_STATUS_FIELD);
            BigDecimal amount;
            if (physical == null) {
                amount = null;
            } else if (GROSS_GMV.equals(field)) {
                amount = sales().grossGmv();
            } else if (REFUND_AMOUNT.equals(field)) {
                amount = sales().refundAmount();
            } else if (payment == null) {
                amount = datasetRowMapper.sumField(physical, datasetVersionId);
            } else {
                amount = datasetRowMapper.sumPaidField(physical, payment, PAID_STATUSES,
                        datasetVersionId);
            }
            inputs.put(field, amount);
            return amount;
        }

        private PaidSalesSummary sales() {
            if (sales == null) {
                var physicalColumns = sourceColumns(salesId);
                sales = paidSales.summarize(tenantId, salesId, version.asOf(), physicalColumns);
                inputs.put(PAID_ROWS, sales.paidRows());
                recordDistinctIfKnown(ORDER_NO, sales.paidOrders());
                recordDistinctIfKnown(USER_ID, sales.payingUsers());
                recordDistinctIfKnown(PRODUCT_CODE, sales.soldSkus());
                if (sales.repeatBuyers() != null && physicalColumns.containsKey(ORDER_NO)
                        && physicalColumns.containsKey(USER_ID)) {
                    inputs.put(REPEAT_BUYERS, sales.repeatBuyers());
                }
            }
            return sales;
        }

        // Optional evidence must not make an independent metric with a zero denominator look incomplete.
        private void recordDistinctIfKnown(String field, BigDecimal count) {
            if (columnsByVersion.get(salesId).containsKey(field) && count != null) {
                inputs.put(distinctKey(field), count);
            }
        }

        private static String distinctKey(String field) {
            return "countDistinctPaid(" + field + ")";
        }

        @Override
        public BigDecimal countRepeatBuyers() {
            countDistinctPaid(ORDER_NO);
            countDistinctPaid(USER_ID);
            return inputs.get(REPEAT_BUYERS);
        }

        @Override
        public BigDecimal countDistinctPaid(String field) {
            if (missingSales()) return null;
            String key = distinctKey(field);
            if (USER_ID.equals(field) || PRODUCT_CODE.equals(field) || ORDER_NO.equals(field)) {
                sales();
                inputs.putIfAbsent(key, null);
                return inputs.get(key);
            }
            Long datasetVersionId = salesId;
            var physicalColumns = sourceColumns(datasetVersionId);
            String physical = physicalColumns.get(field);
            String payment = physicalColumns.get(PAYMENT_STATUS_FIELD);
            BigDecimal count;
            if (physical == null) {
                count = null;
            } else if (payment == null) {
                count = BigDecimal.valueOf(datasetRowMapper.countDistinct(physical, datasetVersionId));
            } else {
                count = BigDecimal.valueOf(datasetRowMapper.countDistinctPaid(physical, payment,
                        PAID_STATUSES, datasetVersionId));
            }
            inputs.put(key, count);
            return count;
        }

        @Override
        public BigDecimal sumWhere(String field, String flagField, BigDecimal threshold) {
            Long datasetVersionId = owners.get(field);
            var physicalColumns = sourceColumns(datasetVersionId);
            String physical = physicalColumns.get(field);
            String flag = physicalColumns.get(flagField);
            BigDecimal amount = physical == null || flag == null || threshold == null ? null
                    : datasetRowMapper.sumWherePositive(physical, flag, threshold, datasetVersionId);
            inputs.put("sumWhere(" + field + "," + flagField + "," + threshold + ")", amount);
            return amount;
        }

        @Override
        public BigDecimal target(String code) {
            String input = "target(" + code + ")";
            if (inputs.containsKey(input)) return inputs.get(input);
            if (budgetId == null) {
                inputs.put(input, null);
                basisReason = BUDGET_MISSING;
                return null;
            }
            sourceColumns(budgetId);
            List<BigDecimal> matches = budgetTargets().stream()
                    .filter(item -> code.equals(item.metric()))
                    .map(BudgetTargetRow::target)
                    .toList();
            if (matches.isEmpty()) {
                inputs.put(input, null);
                basisReason = BUDGET_TARGET_MISSING;
                return null;
            }
            BigDecimal target = matches.getFirst();
            inputs.put(input, target);
            if (matches.size() > 1) {
                basisReason = BUDGET_TARGET_CONFLICT;
                return null;
            }
            if (target == null || target.compareTo(BigDecimal.ZERO) <= 0) {
                basisReason = BUDGET_TARGET_NON_POSITIVE;
                return null;
            }
            return target;
        }

        private List<BudgetTargetRow> budgetTargets() {
            if (budgetTargets == null) {
                var rows = datasetRowMapper.budgetTargets(budgetId);
                budgetTargets = rows == null ? List.of() : rows;
            }
            return budgetTargets;
        }

        @Override
        public BigDecimal metric(String code) {
            String input = "metric(" + code + ")";
            if (inputs.containsKey(input)) return inputs.get(input);
            if (!visiting.add(code)) {
                throw new IllegalArgumentException("cyclic metric reference: " + code);
            }
            try {
                MetricDefinition nested = definitionService.require(tenantId, packCode, code, null);
                if (!StringUtils.hasText(nested.getFormula())) {
                    throw new IllegalArgumentException("metric formula is missing: " + code);
                }
                BigDecimal value = evaluate(nested);
                // Preserve the actual rounded operand shared by both sides of a ratio.
                if (value != null) inputs.put(input, value);
                return value;
            } finally {
                visiting.remove(code);
            }
        }

        private Map<String, String> columns(Long versionId) {
            Map<String, String> columns = new HashMap<>();
            for (FieldMappingVO mapping : fieldMappingService.list(versionId, tenantId)) {
                columns.putIfAbsent(mapping.semanticField(), mapping.physicalColumn());
            }
            return columns;
        }
    }
}
