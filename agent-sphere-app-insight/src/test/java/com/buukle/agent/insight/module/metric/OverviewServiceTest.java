package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.metric.dto.MetricResultVO;
import com.buukle.agent.insight.module.metric.dto.OverviewVO;
import com.buukle.agent.insight.module.metric.service.MetricQueryService;
import com.buukle.agent.insight.module.metric.service.OverviewService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OverviewServiceTest {

    private final DatasetVersionMapper datasetVersionMapper = mock(DatasetVersionMapper.class);
    private final MetricQueryService metricQueryService = mock(MetricQueryService.class);
    private final FindingService findingService = mock(FindingService.class);
    private final OverviewService service = new OverviewService(
            datasetVersionMapper, metricQueryService, findingService);

    @Test
    void returnsEmptyWhenNoDatasetVersion() {
        OverviewVO overview = service.overview(null, 1L, "2026-09");
        assertEquals("EMPTY", overview.dataNature());
        assertEquals("2026-09", overview.period());
        assertTrue(overview.metrics().isEmpty());
        assertTrue(overview.findings().isEmpty());
    }

    @Test
    void returnsImportedMetricsFromDatasetVersion() {
        DatasetVersion version = new DatasetVersion();
        version.setId(7L);
        version.setTenantId(1L);
        version.setAsOf(LocalDate.of(2026, 10, 1));
        when(datasetVersionMapper.selectOne(any())).thenReturn(version);
        when(metricQueryService.query(eq("REV"), eq(7L), eq(1L)))
                .thenReturn(new MetricResultVO("REV", "CNY", new BigDecimal("1500"),
                        7L, "v1", "2026-10-01", 2));
        when(metricQueryService.query(eq("GM"), anyLong(), anyLong()))
                .thenThrow(new IllegalArgumentException("field mapping is missing"));
        when(metricQueryService.query(eq("CONTRIB"), anyLong(), anyLong()))
                .thenThrow(new IllegalArgumentException("field mapping is missing"));
        when(metricQueryService.query(eq("OTD"), anyLong(), anyLong()))
                .thenThrow(new IllegalArgumentException("field mapping is missing"));
        when(metricQueryService.query(eq("AR"), anyLong(), anyLong()))
                .thenThrow(new IllegalArgumentException("field mapping is missing"));
        when(findingService.findings(7L, 1L)).thenReturn(List.of());

        OverviewVO overview = service.overview(7L, 1L, null);

        assertEquals("IMPORTED", overview.dataNature());
        assertEquals("2026-10", overview.period());
        assertEquals(1, overview.metrics().size());
        assertEquals("REV", overview.metrics().get(0).code());
    }

    @Test
    void returnsEmptyWhenDatasetVersionIsNotVisible() {
        when(datasetVersionMapper.selectOne(any())).thenReturn(null);
        OverviewVO overview = service.overview(7L, 2L, null);
        assertEquals("EMPTY", overview.dataNature());
        assertTrue(overview.metrics().isEmpty());
    }
}
