package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import com.buukle.agent.insight.module.metric.mapper.MetricDefinitionMapper;
import com.buukle.agent.insight.module.metric.service.MetricDefinitionService;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MetricDefinitionServiceTest {

    private final MetricDefinitionMapper mapper = mock(MetricDefinitionMapper.class);
    private MetricDefinitionService service;
    private PackRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new PackRegistry(new DefaultResourceLoader());
        registry.load();
        service = new MetricDefinitionService(mapper, registry);
    }

    @Test
    void hidesLegacyDefinitionsFromTheCurrentMetricCatalog() {
        MetricDefinition legacy = definition("REV", "LEGACY");
        MetricDefinition current = definition("SALES_REVENUE", "REGISTERED");
        current.setStatus("ACTIVE");
        when(mapper.selectList(any())).thenReturn(List.of(legacy, current));

        List<MetricDefinition> definitions = service.definitions(1L, "manufacturing");

        assertEquals(List.of("SALES_REVENUE"), definitions.stream()
                .map(MetricDefinition::getMetricCode).toList());
    }

    @Test
    void hidesRetiredRegisteredDefinitionsFromTheCurrentMetricCatalog() {
        MetricDefinition retired = definition("SALES_REVENUE", "REGISTERED");
        retired.setStatus("LEGACY");
        when(mapper.selectList(any())).thenReturn(List.of(retired));

        List<MetricDefinition> definitions = service.definitions(1L, "manufacturing");

        assertEquals(List.of(), definitions);
    }

    private static MetricDefinition definition(String code, String kind) {
        MetricDefinition definition = new MetricDefinition();
        definition.setMetricCode(code);
        definition.setKind(kind);
        definition.setDeleteFlag(false);
        return definition;
    }
}
