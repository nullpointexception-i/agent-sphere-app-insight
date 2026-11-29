package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.FieldMappingVO;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.dataset.service.FieldMappingService;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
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
            definitionService, resultService, fieldMappingService, datasetRowMapper, datasetService);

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
