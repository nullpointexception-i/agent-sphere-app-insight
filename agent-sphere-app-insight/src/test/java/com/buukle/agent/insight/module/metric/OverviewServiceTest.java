package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.metric.dto.OverviewVO;
import com.buukle.agent.insight.module.metric.dto.PackMetricResultVO;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import com.buukle.agent.insight.module.metric.service.OverviewService;
import com.buukle.agent.insight.pack.PackBindingService;
import com.buukle.agent.insight.pack.dto.PackBindingVO;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OverviewServiceTest {

    private final DatasetVersionMapper datasetVersionMapper = mock(DatasetVersionMapper.class);
    private final FindingService findingService = mock(FindingService.class);
    private final MetricResultService packMetricResults = mock(MetricResultService.class);
    private final PackBindingService packBindings = mock(PackBindingService.class);
    private final OverviewService service = new OverviewService(
            datasetVersionMapper, findingService);
    private final OverviewService currentService = new OverviewService(
            datasetVersionMapper, findingService, packMetricResults, packBindings);

    @Test
    void returnsEmptyWhenNoDatasetVersion() {
        OverviewVO overview = service.overview(null, 1L, "2026-09");
        assertEquals("EMPTY", overview.dataNature());
        assertEquals("2026-09", overview.period());
        assertTrue(overview.metrics().isEmpty());
        assertTrue(overview.findings().isEmpty());
    }

    @Test
    void doesNotUseTheRetiredMetricCompatibilityPathWithoutCurrentPackResults() {
        DatasetVersion version = new DatasetVersion();
        version.setId(7L);
        version.setTenantId(1L);
        version.setAsOf(LocalDate.of(2026, 10, 1));
        when(datasetVersionMapper.selectOne(any())).thenReturn(version);
        when(findingService.findings(7L, 1L)).thenReturn(List.of());

        OverviewVO overview = service.overview(7L, 1L, null);

        assertEquals("IMPORTED", overview.dataNature());
        assertEquals("2026-10", overview.period());
        assertTrue(overview.metrics().isEmpty());
    }

    @Test
    void readsCurrentPackResultsInsteadOfLegacyMetricCodes() {
        DatasetVersion version = new DatasetVersion();
        version.setId(7L);
        version.setTenantId(1L);
        version.setAsOf(LocalDate.of(2026, 10, 1));
        when(datasetVersionMapper.selectOne(any())).thenReturn(version);
        when(packBindings.list(1L)).thenReturn(List.of(new PackBindingVO(1L, 1L,
                "manufacturing", "1.0.0", "ACTIVE", java.util.Map.of(), null, null)));
        when(packMetricResults.performance(eq(1L), eq("manufacturing"), eq(7L),
                eq("2026-10"), eq(MetricResultService.SCOPE_ALL), isNull()))
                .thenReturn(List.of(new PackMetricResultVO(11L, "SALES_REVENUE", "1.0.0",
                        7L, "2026-10", LocalDate.of(2026, 10, 1), "ALL", null,
                        BigDecimal.valueOf(100), "CNY", "COMPUTED", null, "manufacturing",
                        "sumPaid(gross_gmv)", null, null, null, null)));
        when(findingService.findings(7L, 1L)).thenReturn(List.of());

        OverviewVO overview = currentService.overview(7L, 1L, null);

        assertEquals(List.of("SALES_REVENUE"), overview.metrics().stream()
                .map(OverviewVO.MetricVO::code).toList());
    }

    @Test
    void returnsEmptyWhenDatasetVersionIsNotVisible() {
        when(datasetVersionMapper.selectOne(any())).thenReturn(null);
        OverviewVO overview = service.overview(7L, 2L, null);
        assertEquals("EMPTY", overview.dataNature());
        assertTrue(overview.metrics().isEmpty());
    }
}
