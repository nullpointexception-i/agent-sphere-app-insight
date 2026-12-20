package com.buukle.agent.insight.module.scenario;

import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import com.buukle.agent.insight.pack.PackBindingService;
import com.buukle.agent.insight.pack.dto.PackBindingVO;
import com.buukle.agent.insight.module.scenario.dto.ScenarioCreateDTO;
import com.buukle.agent.insight.module.scenario.dto.ScenarioResultVO;
import com.buukle.agent.insight.module.scenario.mapper.ScenarioMapper;
import com.buukle.agent.insight.module.scenario.service.ScenarioService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ScenarioServiceTest {

    private final ScenarioMapper scenarioMapper = mock(ScenarioMapper.class);
    private final DatasetVersionMapper datasetVersionMapper = mock(DatasetVersionMapper.class);
    private final MetricResultService metricResultService = mock(MetricResultService.class);
    private final PackBindingService packBindingService = mock(PackBindingService.class);
    private final ScenarioService service = new ScenarioService(
            scenarioMapper, datasetVersionMapper, null, new ObjectMapper(), metricResultService,
            packBindingService);

    @Test
    void appliesPriceAndVolumeAssumptions() {
        DatasetVersion version = new DatasetVersion();
        version.setId(7L);
        version.setTenantId(1L);
        when(datasetVersionMapper.selectOne(any())).thenReturn(version);
        when(packBindingService.list(1L)).thenReturn(List.of(activeBinding()));
        when(metricResultService.list(1L, "manufacturing", "SALES_REVENUE", 7L, null))
                .thenReturn(List.of(result("SALES_REVENUE", 1000, 1000)));
        when(metricResultService.list(1L, "manufacturing", "GROSS_MARGIN", 7L, null))
                .thenReturn(List.of(result("GROSS_MARGIN", 0, 200)));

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

    private static PackBindingVO activeBinding() {
        return new PackBindingVO(1L, 1L, "manufacturing", "1.0.0", "ACTIVE",
                java.util.Map.of(), null, null);
    }

    private static MetricResult result(String code, int value, int numerator) {
        MetricResult result = new MetricResult();
        result.setMetricCode(code);
        result.setValue(BigDecimal.valueOf(value));
        result.setNumerator(BigDecimal.valueOf(numerator));
        return result;
    }
}
