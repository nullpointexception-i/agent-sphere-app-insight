package com.buukle.agent.insight.module.scenario;

import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.metric.dto.MetricResultVO;
import com.buukle.agent.insight.module.metric.service.MetricQueryService;
import com.buukle.agent.insight.module.scenario.dto.ScenarioCreateDTO;
import com.buukle.agent.insight.module.scenario.dto.ScenarioResultVO;
import com.buukle.agent.insight.module.scenario.mapper.ScenarioMapper;
import com.buukle.agent.insight.module.scenario.service.ScenarioService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ScenarioServiceTest {

    private final ScenarioMapper scenarioMapper = mock(ScenarioMapper.class);
    private final DatasetVersionMapper datasetVersionMapper = mock(DatasetVersionMapper.class);
    private final MetricQueryService metricQueryService = mock(MetricQueryService.class);
    private final ScenarioService service = new ScenarioService(
            scenarioMapper, datasetVersionMapper, metricQueryService, new ObjectMapper());

    @Test
    void appliesPriceAndVolumeAssumptions() {
        DatasetVersion version = new DatasetVersion();
        version.setId(7L);
        version.setTenantId(1L);
        when(datasetVersionMapper.selectOne(any())).thenReturn(version);
        when(metricQueryService.query(eq("REV"), eq(7L), eq(1L)))
                .thenReturn(new MetricResultVO("REV", "CNY", new BigDecimal("1000"),
                        7L, "v1", "2026-10-01", 10));
        when(metricQueryService.query(eq("GM"), eq(7L), eq(1L)))
                .thenReturn(new MetricResultVO("GM", "CNY", new BigDecimal("200"),
                        7L, "v1", "2026-10-01", 10));

        ScenarioResultVO result = service.preview(
                new ScenarioCreateDTO("price up", 7L,
                        BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ZERO, null), 1L);

        assertEquals(new BigDecimal("1100.00"), result.scenarioRevenue());
        assertEquals(new BigDecimal("100.00"), result.revenueDelta());
        assertEquals(new BigDecimal("300.00"), result.scenarioGrossProfit());
        assertEquals(new BigDecimal("100.00"), result.grossProfitDelta());
        assertEquals(new BigDecimal("0.2727"), result.scenarioMargin());
    }

    @Test
    void rejectsOutOfRangeAssumptions() {
        assertThrows(IllegalArgumentException.class, () -> service.preview(
                new ScenarioCreateDTO("bad", 7L,
                        BigDecimal.valueOf(150), BigDecimal.ZERO, BigDecimal.ZERO, null), 1L));
    }
}
