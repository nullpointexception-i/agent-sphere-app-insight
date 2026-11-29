package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.mapper.MetricResultMapper;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class MetricResultServiceTest {

    private final MetricResultMapper mapper = mock(MetricResultMapper.class);
    private final MetricResultService service = new MetricResultService(mapper);

    @Test
    void savesComputedSnapshot() {
        MetricResult result = new MetricResult();
        result.setTenantId(1L);
        result.setPackCode("manufacturing");
        result.setMetricCode("REV");
        result.setMetricVersion("1.0.0");
        result.setValue(BigDecimal.TEN);

        MetricResult saved = service.save(result);

        assertEquals("COMPUTED", saved.getStatus());
        verify(mapper).insert(any(MetricResult.class));
    }
}
