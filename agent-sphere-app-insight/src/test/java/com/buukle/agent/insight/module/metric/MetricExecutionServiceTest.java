package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.BudgetTargetRow;
import com.buukle.agent.insight.module.dataset.dto.FieldMappingVO;
import com.buukle.agent.insight.module.dataset.dto.PaidSalesSummary;
import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseVO;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.dataset.service.ExpenseService;
import com.buukle.agent.insight.module.dataset.service.FieldMappingService;
import com.buukle.agent.insight.module.dataset.service.FulfillmentService;
import com.buukle.agent.insight.module.dataset.service.ManufacturingCostService;
import com.buukle.agent.insight.module.dataset.service.PaidSalesService;
import com.buukle.agent.insight.module.metric.dto.MetricBasis;
import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.service.MetricDefinitionService;
import com.buukle.agent.insight.module.metric.service.MetricExecutionService;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MetricExecutionServiceTest {

    private final MetricDefinitionService definitionService = mock(MetricDefinitionService.class);
    private final MetricResultService resultService = mock(MetricResultService.class);
    private final FieldMappingService fieldMappingService = mock(FieldMappingService.class);
    private final DatasetRowMapper datasetRowMapper = mock(DatasetRowMapper.class);
    private final DatasetService datasetService = mock(DatasetService.class);
    private final MetricExecutionService service = new MetricExecutionService(
            definitionService, resultService, fieldMappingService, datasetRowMapper, datasetService,
            new PaidSalesService(datasetRowMapper), mock(ManufacturingCostService.class),
            mock(ExpenseService.class), mock(FulfillmentService.class));

    @Test
    void cannotRelabelOctoberDataAsNovember() {
        when(datasetService.version(1L, 1L)).thenReturn(version());
        when(definitionService.require(1L, "manufacturing", "REV", null))
                .thenReturn(definition("REV", "sum(net_revenue)"));

        var error = assertThrows(IllegalArgumentException.class,
                () -> service.execute(1L, "manufacturing", "REV", 1L, "2026-11"));

        assertTrue(error.getMessage().contains("period"));
    }

    @Test
    void rejectsLegacyMetricDefinitionsForNewCalculations() {
        when(datasetService.version(1L, 1L)).thenReturn(version());
        MetricDefinition legacy = definition("REV", "sum(net_revenue)");
        legacy.setKind("LEGACY");
        when(definitionService.require(1L, "manufacturing", "REV", null)).thenReturn(legacy);

        var error = assertThrows(IllegalArgumentException.class,
                () -> service.execute(1L, "manufacturing", "REV", 1L, "2026-10"));

        assertEquals("legacy metric cannot be used for new calculations; select a current metric",
                error.getMessage());
    }

    @Test
    void evaluatesRegisteredMetricAndSavesSnapshot() {
        when(datasetService.version(1L, 1L)).thenReturn(version());
        when(fieldMappingService.list(1L, 1L)).thenReturn(List.of(
                mapping("net_revenue", "col_net"),
                mapping("cost_of_sales", "col_cost")));
        when(datasetRowMapper.sumField("col_net", 1L)).thenReturn(BigDecimal.valueOf(100));
        when(datasetRowMapper.sumField("col_cost", 1L)).thenReturn(BigDecimal.valueOf(60));
        when(definitionService.require(eq(1L), eq("manufacturing"), eq("REV"), any()))
                .thenReturn(definition("REV", "sum(net_revenue) - sum(cost_of_sales)"));
        when(resultService.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        MetricResult result = service.execute(1L, "manufacturing", "REV", 1L, "2026-10");

        assertEquals(0, result.getValue().compareTo(BigDecimal.valueOf(40)));
        assertEquals("REV", result.getMetricCode());
        assertEquals("2026-10", result.getPeriod());
    }


    @Test
    void computesSalesRevenueOrderValueAndRefundRateFromPaidAggregates() {
        when(datasetService.version(1L, 1L)).thenReturn(version());
        when(fieldMappingService.list(1L, 1L)).thenReturn(List.of(
                mapping("order_no", "order_no"),
                mapping("gross_gmv", "gross_gmv"),
                mapping("refund_amount", "refund_amount")));
        when(datasetRowMapper.paidSales(eq(1L), eq(1L), eq(version().asOf()), any(), any(), eq(2), anyString()))
                .thenReturn(paidSales());
        when(definitionService.require(eq(1L), eq("manufacturing"), eq("SALES_REVENUE"), isNull()))
                .thenReturn(definition("SALES_REVENUE",
                        "round((sumPaid(gross_gmv) - sumPaid(refund_amount)) / 1.13, 0)"));
        when(definitionService.require(eq(1L), eq("manufacturing"), eq("AOV"), isNull()))
                .thenReturn(definition("AOV",
                        "ratio((sumPaid(gross_gmv) - sumPaid(refund_amount)), countDistinctPaid(order_no))"));
        when(definitionService.require(eq(1L), eq("manufacturing"), eq("REFUND_RATE"), isNull()))
                .thenReturn(definition("REFUND_RATE",
                        "ratio(sumPaid(refund_amount), sumPaid(gross_gmv))"));
        when(resultService.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        MetricResult revenue = service.execute(1L, "manufacturing", "SALES_REVENUE", 1L, "2026-10");
        MetricResult orderValue = service.execute(1L, "manufacturing", "AOV", 1L, "2026-10");
        MetricResult refundRate = service.execute(1L, "manufacturing", "REFUND_RATE", 1L, "2026-10");

        assertEquals(0, revenue.getValue().compareTo(BigDecimal.valueOf(61407)));
        assertEquals(0, orderValue.getValue().compareTo(BigDecimal.valueOf(6939)));
        assertEquals(0, orderValue.getNumerator().compareTo(BigDecimal.valueOf(69390)));
        assertEquals(0, orderValue.getDenominator().compareTo(BigDecimal.TEN));
        assertEquals(0, refundRate.getValue().compareTo(new BigDecimal("0.034775")));
        assertEquals(0, refundRate.getNumerator().compareTo(BigDecimal.valueOf(2500)));
        assertEquals(0, refundRate.getDenominator().compareTo(BigDecimal.valueOf(71890)));
        MetricBasis basis = MetricBasis.read(revenue.getSourceRef());
        assertEquals(0, basis.inputs().get("gross_gmv").compareTo(BigDecimal.valueOf(71890)));
        assertEquals(0, basis.inputs().get("refund_amount").compareTo(BigDecimal.valueOf(2500)));
        assertEquals("2026-10", revenue.getPeriod());
        assertEquals(1L, revenue.getDatasetVersionId());
    }

    @Test
    void computesRevenueAttainmentFromTheConfirmedBudgetSource() {
        DatasetVersionVO monthly = monthlyVersion();
        when(datasetService.version(9L, 1L)).thenReturn(monthly);
        when(fieldMappingService.list(101L, 1L)).thenReturn(List.of(
                mapping("gross_gmv", "gross_gmv"), mapping("refund_amount", "refund_amount")));
        when(fieldMappingService.list(102L, 1L)).thenReturn(List.of(
                mapping("budget_metric", "budget_metric", "TEXT", null),
                mapping("budget_target", "budget_target")));
        when(datasetRowMapper.paidSales(eq(1L), eq(101L), eq(monthly.asOf()), any(), any(), eq(2), anyString()))
                .thenReturn(paidSales());
        when(datasetRowMapper.budgetTargets(102L)).thenReturn(List.of(
                new BudgetTargetRow("SALES_REVENUE", BigDecimal.valueOf(65000))));
        var revenue = definition("SALES_REVENUE", "round((sumPaid(gross_gmv) - sumPaid(refund_amount)) / 1.13, 0)");
        var attainment = definition("SALES_REVENUE_ATTAINMENT",
                "ratio(metric(SALES_REVENUE), target(SALES_REVENUE))");
        attainment.setUnit("RATIO");
        attainment.setAggregation("RATIO");
        when(definitionService.require(eq(1L), eq("manufacturing"), eq("SALES_REVENUE_ATTAINMENT"), isNull()))
                .thenReturn(attainment);
        when(definitionService.require(eq(1L), eq("manufacturing"), eq("SALES_REVENUE"), isNull()))
                .thenReturn(revenue);
        when(resultService.save(any())).thenAnswer(invocation -> {
            MetricResult saved = invocation.getArgument(0);
            saved.setStatus(saved.getValue() == null ? "NOT_CALCULABLE" : "COMPUTED");
            return saved;
        });

        MetricResult result = service.execute(1L, "manufacturing", "SALES_REVENUE_ATTAINMENT", 9L, "2026-10");

        assertEquals(0, result.getValue().compareTo(new BigDecimal("0.944723")));
        assertEquals(0, result.getNumerator().compareTo(BigDecimal.valueOf(61407)));
        assertEquals(0, result.getDenominator().compareTo(BigDecimal.valueOf(65000)));
        assertEquals("COMPUTED", result.getStatus());
        assertEquals(0, MetricBasis.read(result.getSourceRef()).inputs()
                .get("target(SALES_REVENUE)").compareTo(BigDecimal.valueOf(65000)));
    }

    @Test
    void usesThePaymentStatusColumnWhenASelectedSalesVersionRetainsIt() {
        when(datasetService.version(1L, 1L)).thenReturn(version());
        when(fieldMappingService.list(1L, 1L)).thenReturn(List.of(
                mapping("gross_gmv", "gross_gmv"), mapping("refund_amount", "refund_amount"),
                mapping("payment_status", "payment_status")));
        when(datasetRowMapper.paidSales(eq(1L), eq(1L), eq(version().asOf()),
                argThat(columns -> "payment_status".equals(columns.get("payment_status"))), any(), eq(2), anyString()))
                .thenReturn(paidSales());
        when(definitionService.require(eq(1L), eq("manufacturing"), eq("SALES_REVENUE"), isNull()))
                .thenReturn(definition("SALES_REVENUE",
                        "round((sumPaid(gross_gmv) - sumPaid(refund_amount)) / 1.13, 0)"));
        when(resultService.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        MetricResult result = service.execute(1L, "manufacturing", "SALES_REVENUE", 1L, "2026-10");

        assertEquals(0, result.getValue().compareTo(BigDecimal.valueOf(61407)));
    }

    @Test
    void distinguishesZeroSalesFromMissingOrderInput() {
        when(datasetService.version(1L, 1L)).thenReturn(version());
        when(fieldMappingService.list(1L, 1L)).thenReturn(List.of(
                mapping("gross_gmv", "gross_gmv"), mapping("refund_amount", "refund_amount")));
        when(datasetRowMapper.paidSales(eq(1L), eq(1L), eq(version().asOf()), any(), any(), eq(2), anyString()))
                .thenReturn(new PaidSalesSummary(BigDecimal.ONE, null, null, null, null,
                        BigDecimal.ZERO, BigDecimal.ZERO));
        when(definitionService.require(eq(1L), eq("manufacturing"), eq("REFUND_RATE"), isNull()))
                .thenReturn(definition("REFUND_RATE",
                        "ratio(sumPaid(refund_amount), sumPaid(gross_gmv))"));
        when(resultService.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        MetricResult result = service.execute(1L, "manufacturing", "REFUND_RATE", 1L, "2026-10");

        assertNull(result.getValue());
        assertEquals("NOT_CALCULABLE", result.getStatus());
        assertEquals(0, result.getDenominator().compareTo(BigDecimal.ZERO));
    }

    @Test
    void evaluatesDerivedMetricWithNestedMetric() {
        when(datasetService.version(1L, 1L)).thenReturn(version());
        when(fieldMappingService.list(1L, 1L)).thenReturn(List.of(mapping("net_revenue", "col_net")));
        when(datasetRowMapper.sumField(anyString(), anyLong())).thenReturn(BigDecimal.valueOf(100));
        when(definitionService.require(eq(1L), eq("manufacturing"), eq("RATE"), any()))
                .thenReturn(definition("RATE", "ratio(metric(REV), 200)"));
        when(definitionService.require(eq(1L), eq("manufacturing"), eq("REV"), any()))
                .thenReturn(definition("REV", "sum(net_revenue)"));
        when(resultService.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        MetricResult result = service.execute(1L, "manufacturing", "RATE", 1L, "2026-10");

        assertEquals(0, result.getValue().compareTo(BigDecimal.valueOf(0.5)));
    }

    @Test
    void skipsUnpublishedAndOtherMonthsEvenWhenTheyHaveValues() {
        var draft = new DatasetVersionVO(3L, 1L, "Orders", "v3", "RELEASED",
                LocalDate.of(2026, 10, 31), 10L, "tester", null);
        var november = new DatasetVersionVO(2L, 1L, "Orders", "v2", "PUBLISHED",
                LocalDate.of(2026, 11, 30), 10L, "tester", null);
        when(datasetService.versions(1L, null)).thenReturn(List.of(draft, november, version()));
        when(datasetService.version(3L, 1L)).thenReturn(draft);
        when(fieldMappingService.list(anyLong(), eq(1L)))
                .thenReturn(List.of(mapping("net_revenue", "col_net")));
        when(datasetRowMapper.sumField("col_net", 3L)).thenReturn(BigDecimal.valueOf(350));
        when(datasetRowMapper.sumField("col_net", 2L)).thenReturn(BigDecimal.valueOf(200));
        when(datasetRowMapper.sumField("col_net", 1L)).thenReturn(BigDecimal.valueOf(100));
        when(definitionService.require(1L, "manufacturing", "REV", null))
                .thenReturn(definition("REV", "sum(net_revenue)"));
        when(resultService.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        assertThrows(IllegalArgumentException.class,
                () -> service.execute(1L, "manufacturing", "REV", 3L, "2026-10"));
        var october = service.executeAuto(1L, "manufacturing", "REV", "2026-10");
        assertEquals(1L, october.getDatasetVersionId());
        assertEquals(BigDecimal.valueOf(100), october.getValue());
    }

    @Test
    void autoSelectsFirstVersionWithMappedFields() {
        when(datasetService.versions(eq(1L), isNull()))
                .thenReturn(List.of(version(1L), version(2L)));
        when(fieldMappingService.list(1L, 1L)).thenReturn(List.of());
        when(fieldMappingService.list(2L, 1L))
                .thenReturn(List.of(mapping("net_revenue", "col_net")));
        when(datasetRowMapper.sumField("col_net", 2L)).thenReturn(BigDecimal.valueOf(100));
        when(definitionService.require(eq(1L), eq("manufacturing"), eq("REV"), any()))
                .thenReturn(definition("REV", "sum(net_revenue)"));
        when(resultService.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        MetricResult result = service.executeAuto(1L, "manufacturing", "REV", "2026-10");

        assertEquals(2L, result.getDatasetVersionId());
        assertEquals(0, result.getValue().compareTo(BigDecimal.valueOf(100)));
    }

    private static PaidSalesSummary paidSales() {
        return new PaidSalesSummary(BigDecimal.TEN, BigDecimal.TEN, null, null, null,
                BigDecimal.valueOf(71890), BigDecimal.valueOf(2500));
    }

    private static DatasetVersionVO monthlyVersion() {
        var sources = List.of(
                new MonthlyReleaseVO.Source(101L, "sales-v1", "sales", 10, BigDecimal.valueOf(71890),
                        1L, 11L, "sales.xlsx", "Sales", null, null, false),
                new MonthlyReleaseVO.Source(102L, "budget-v1", "budget", 2, BigDecimal.valueOf(69000),
                        2L, 12L, "budget.xlsx", "Budget", null, null, false));
        return new DatasetVersionVO(9L, 3L, "2026-10", "2026-10-v1", "PUBLISHED",
                LocalDate.of(2026, 10, 31), 12L, "tester", null, "monthly", sources);
    }

    private static DatasetVersionVO version() {
        return version(1L);
    }

    private static DatasetVersionVO version(Long id) {
        return new DatasetVersionVO(id, 1L, "Orders", "v" + id, "PUBLISHED",
                LocalDate.of(2026, 10, 31), 10L, "tester", null);
    }

    private static FieldMappingVO mapping(String semantic, String physical) {
        return new FieldMappingVO(semantic, physical, physical, "NUMBER", "CNY", false);
    }

    private static FieldMappingVO mapping(String semantic, String physical, String dataType, String unit) {
        return new FieldMappingVO(semantic, physical, physical, dataType, unit, false);
    }

    private static MetricDefinition definition(String code, String formula) {
        MetricDefinition definition = new MetricDefinition();
        definition.setId(1L);
        definition.setTenantId(1L);
        definition.setPackCode("manufacturing");
        definition.setMetricCode(code);
        definition.setName(code);
        definition.setUnit("CNY");
        definition.setAggregation("SUM");
        definition.setFormula(formula);
        definition.setVersion("1.0.0");
        return definition;
    }
}
