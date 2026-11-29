package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import com.buukle.agent.insight.module.metric.mapper.MetricDefinitionMapper;
import com.buukle.agent.insight.module.metric.service.MetricDefinitionService;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MetricDefinitionServiceTest {

    private final MetricDefinitionMapper mapper = mock(MetricDefinitionMapper.class);
    private final MetricDefinitionService service = new MetricDefinitionService(mapper);
    private PackRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new PackRegistry(new DefaultResourceLoader());
        registry.load();
    }

    @Test
    void syncsEveryMetricDeclaredByPack() {
        PackManifest manifest = registry.require("manufacturing");
        when(mapper.selectOne(any())).thenReturn(null);

        service.sync(1L, "manufacturing", manifest);

        verify(mapper, times(manifest.metrics().size()))
                .insert(any(MetricDefinition.class));
    }
}
