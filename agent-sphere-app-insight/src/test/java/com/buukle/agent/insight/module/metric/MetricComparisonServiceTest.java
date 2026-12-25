package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.dataset.dto.DatasetPeriodVO;
import com.buukle.agent.insight.module.dataset.dto.DatasetPeriodsVO;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.metric.dto.MetricBenchmarkVO;
import com.buukle.agent.insight.module.metric.dto.MetricGoalVO;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.mapper.MetricResultMapper;
import com.buukle.agent.insight.module.metric.service.MetricBenchmarkService;
import com.buukle.agent.insight.module.metric.service.MetricComparisonService;
import com.buukle.agent.insight.module.metric.service.MetricGoalService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MetricComparisonServiceTest {
    private final MetricResultMapper results = mock(MetricResultMapper.class);
    private final DatasetService datasets = mock(DatasetService.class);
    private final MetricBenchmarkService benchmarks = mock(MetricBenchmarkService.class);
    private final MetricGoalService goals = mock(MetricGoalService.class);
    private final MetricComparisonService service = new MetricComparisonService(
            results, datasets, benchmarks, goals);

    @Test
    void resolvesExactPreviousAndYearAgoWithSameDefinitionAcrossYearEnd() {
        when(datasets.currentRelease(1L, "2026-12")).thenReturn(release(12L, "2026-12-v1", "2026-12-31"));
        when(datasets.currentRelease(1L, "2026-11")).thenReturn(release(11L, "2026-11-v1", "2026-11-30"));
        when(datasets.currentRelease(1L, "2025-12")).thenReturn(release(10L, "2025-12-v2", "2025-12-31"));
        when(results.selectList(any())).thenReturn(List.of(
                result(21L, "2026-11", 11L, "2026-11-30", "v1", "sum(net_revenue)", 100),
                result(22L, "2025-12", 10L, "2025-12-31", "v1", "sum(net_revenue)", 80)));

        var comparison = service.resolve(1L, "manufacturing", "REV", "v1",
                "sum(net_revenue)", "CNY", "2027-01", "ALL", null, BigDecimal.valueOf(120), "COMPUTED");

        assertThat(comparison.previous().period()).isEqualTo("2026-12");
        assertThat(comparison.previous().reason()).isEqualTo("MISSING_HISTORY");
        assertThat(comparison.yearAgo().period()).isEqualTo("2026-01");
        assertThat(comparison.yearAgo().reason()).isEqualTo("MISSING_HISTORY");

        var december = service.resolve(1L, "manufacturing", "REV", "v1",
                "sum(net_revenue)", "CNY", "2026-12", "ALL", null, BigDecimal.valueOf(120), "COMPUTED");
        assertThat(december.previous().value()).isEqualByComparingTo("100");
        assertThat(december.previous().datasetVersionId()).isEqualTo(11L);
        assertThat(december.previous().datasetVersion()).isEqualTo("2026-11-v1");
        assertThat(december.previous().delta()).isEqualByComparingTo("20");
        assertThat(december.previous().relativeChange()).isEqualByComparingTo("0.2");
        assertThat(december.yearAgo().value()).isEqualByComparingTo("80");
        assertThat(december.yearAgo().delta()).isEqualByComparingTo("40");
    }

    @Test
    void doesNotUseNearestVersionAndDistinguishesDefinitionMismatch() {
        when(datasets.currentRelease(1L, "2026-10")).thenReturn(null);
        when(datasets.periods(1L)).thenReturn(new DatasetPeriodsVO(
                List.of("2026-10"), "2026-10", List.of(new DatasetPeriodVO(
                "2026-10", null, null, null, null, 2,
                List.of(new DatasetPeriodVO.PublishedVersion(31L, "v31", LocalDate.of(2026, 10, 31), 1L),
                        new DatasetPeriodVO.PublishedVersion(32L, "v32", LocalDate.of(2026, 10, 31), 1L))))));
        when(results.selectList(any())).thenReturn(List.of());

        var comparison = service.resolve(1L, "manufacturing", "REV", "v2",
                "sum(new_revenue)", "CNY", "2026-11", "ALL", null, BigDecimal.TEN, "COMPUTED");

        assertThat(comparison.previous().reason()).isEqualTo("INCOMPARABLE_VERSION");
        assertThat(comparison.yearAgo().reason()).isEqualTo("MISSING_HISTORY");
    }

    @Test
    void preservesZeroAsAValueAndReportsZeroBaselineWithoutFabricatingPercent() {
        when(datasets.currentRelease(1L, "2026-11")).thenReturn(release(11L, "v11", "2026-11-30"));
        MetricResult zero = result(11L, "2026-11", 11L, "2026-11-30", "v1", "ratio(refund,gmv)", 0);
        zero.setMetricCode("REFUND_RATE");
        zero.setUnit("RATIO");
        MetricResult moneyZero = result(12L, "2026-11", 11L, "2026-11-30", "v1", "sum(revenue)", 0);
        when(results.selectList(any())).thenReturn(List.of(zero, moneyZero));

        var comparison = service.resolve(1L, "manufacturing", "REFUND_RATE", "v1",
                "ratio(refund,gmv)", "RATIO", "2026-12", "ALL", null,
                BigDecimal.valueOf(0.05), "COMPUTED");

        assertThat(comparison.previous().value()).isZero();
        assertThat(comparison.previous().delta()).isEqualByComparingTo("0.05");
        assertThat(comparison.previous().percentagePoints()).isEqualByComparingTo("5");
        assertThat(comparison.previous().relativeChange()).isNull();
        assertThat(comparison.previous().changeReason()).isNull();

        var money = service.resolve(1L, "manufacturing", "REV", "v1",
                "sum(revenue)", "CNY", "2026-12", "ALL", null,
                BigDecimal.TEN, "COMPUTED");
        assertThat(money.previous().changeReason()).isEqualTo("ZERO_BASELINE");
        assertThat(money.previous().relativeChange()).isNull();
    }

    @Test
    void includesOnlyActiveFormalBenchmarksAndSurfacesTargetConflicts() {
        when(datasets.currentRelease(1L, "2026-11")).thenReturn(release(11L, "v11", "2026-11-30"));
        when(results.selectList(any())).thenReturn(List.of());
        when(benchmarks.applicable(1L, "manufacturing", "REV", "ALL", null, "2026-12"))
                .thenReturn(List.of(new MetricBenchmarkVO(9L, "REV", "ALL", null, "INTERNAL",
                        "Approved standard", BigDecimal.valueOf(90), "source-register", "2026-01", null, "ACTIVE")));
        when(goals.approved(1L, "REV", "2026-12")).thenReturn(List.of(
                new MetricGoalVO(5L, "REV", "2026-12", null, BigDecimal.valueOf(90), "CNY", "budget-a", null, "APPROVED", null),
                new MetricGoalVO(6L, "REV", "2026-12", null, BigDecimal.valueOf(100), "CNY", "budget-b", null, "APPROVED", null)));

        var comparison = service.resolve(1L, "manufacturing", "REV", "v1",
                "sum(revenue)", "CNY", "2026-12", "ALL", null,
                BigDecimal.valueOf(120), "COMPUTED");

        assertThat(comparison.benchmark().value()).isEqualByComparingTo("90");
        assertThat(comparison.benchmark().source()).isEqualTo("source-register");
        assertThat(comparison.benchmark().version()).isEqualTo("9");
        assertThat(comparison.benchmark().delta()).isEqualByComparingTo("30");
        assertThat(comparison.target().status()).isEqualTo("CONFLICT");
        assertThat(comparison.target().reason()).isEqualTo("TARGET_CONFLICT");
    }

    private static DatasetVersionVO release(long id, String version, String asOf) {
        return new DatasetVersionVO(id, 1L, "Monthly", version, "PUBLISHED",
                LocalDate.parse(asOf), 1L, "tester", null, null, List.of());
    }

    private static MetricResult result(long id, String period, long versionId, String asOf,
                                       String metricVersion, String formula, int value) {
        MetricResult result = new MetricResult();
        result.setId(id);
        result.setTenantId(1L);
        result.setPackCode("manufacturing");
        result.setMetricCode("REV");
        result.setMetricVersion(metricVersion);
        result.setDatasetVersionId(versionId);
        result.setPeriod(period);
        result.setAsOf(LocalDate.parse(asOf));
        result.setScopeType("ALL");
        result.setValue(BigDecimal.valueOf(value));
        result.setUnit("CNY");
        result.setFormulaSnapshot(formula);
        result.setStatus("COMPUTED");
        result.setDeleteFlag(false);
        return result;
    }
}
