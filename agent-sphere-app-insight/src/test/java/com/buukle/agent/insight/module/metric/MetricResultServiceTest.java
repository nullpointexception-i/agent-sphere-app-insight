package com.buukle.agent.insight.module.metric;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.buukle.agent.insight.module.dataset.dto.DatasetPeriodVO;
import com.buukle.agent.insight.module.dataset.dto.DatasetPeriodsVO;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.metric.dto.PackMetricSeriesVO;
import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.mapper.MetricResultMapper;
import com.buukle.agent.insight.module.metric.service.MetricDefinitionService;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MetricResultServiceTest {

    @BeforeAll
    static void initLambdaCache() {
        // Inspecting the emitted wrapper needs the MyBatis-Plus column cache, normally built at boot.
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""),
                MetricResult.class);
    }

    private final MetricResultMapper mapper = mock(MetricResultMapper.class);
    private final MetricDefinitionService definitions = mock(MetricDefinitionService.class);
    private final DatasetService datasets = mock(DatasetService.class);
    private final MetricResultService service = new MetricResultService(mapper, definitions, datasets);

    @Test
    void trendUsesOnlyTheConfirmedPublishedVersionAndLeavesMissingMonthsBlank() {
        MetricDefinition definition = definition();
        when(definitions.require(1L, "manufacturing", "REV", null)).thenReturn(definition);
        when(datasets.periods(1L)).thenReturn(new DatasetPeriodsVO(
                List.of("2026-11", "2026-10", "2026-09"), "2026-11", List.of(
                        period("2026-11", 11L, LocalDate.of(2026, 11, 30)),
                        new DatasetPeriodVO("2026-10", null, null, null, null, 0, List.of()),
                        period("2026-09", 9L, LocalDate.of(2026, 9, 30)))));
        when(mapper.selectList(any())).thenReturn(List.of(
                result(111L, "2026-11", 11L, LocalDate.of(2026, 11, 30), 110),
                result(109L, "2026-10", 10L, LocalDate.of(2026, 10, 31), 100),
                result(99L, "2026-09", 9L, LocalDate.of(2026, 9, 30), 90)));

        PackMetricSeriesVO series = service.series(1L, "manufacturing", "REV",
                List.of("2026-09", "2026-10", "2026-11"), null);

        assertEquals(List.of("2026-09", "2026-10", "2026-11"),
                series.points().stream().map(PackMetricSeriesVO.Point::period).toList());
        assertEquals(99L, series.points().get(0).resultId());
        assertNull(series.points().get(1).resultId());
        assertEquals(111L, series.points().get(2).resultId());
    }

    @Test
    void trendPrefersTheConfirmedMonthlyReleaseOverStandaloneSourceResults() {
        MetricDefinition definition = definition();
        DatasetVersionVO release = new DatasetVersionVO(100L, 1L, "Monthly", "m100", "PUBLISHED",
                LocalDate.of(2026, 10, 31), 2L, "tester", null, null,
                List.of(new com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseVO.Source(
                        10L, "v10", "sales", 2L, BigDecimal.valueOf(100), 1L, 1L,
                        "sales.xlsx", "Sales", null, null, false)));
        when(definitions.require(1L, "manufacturing", "REV", null)).thenReturn(definition);
        when(datasets.currentRelease(1L, "2026-10")).thenReturn(release);
        when(mapper.selectList(any())).thenReturn(List.of(
                result(109L, "2026-10", 10L, LocalDate.of(2026, 10, 31), 999),
                result(110L, "2026-10", 100L, LocalDate.of(2026, 10, 31), 100)));

        PackMetricSeriesVO series = service.series(1L, "manufacturing", "REV",
                List.of("2026-10"), null);

        assertEquals(110L, series.points().getFirst().resultId());
        assertEquals(BigDecimal.valueOf(100), series.points().getFirst().value());
    }

    @Test
    void trendRejectsAStandaloneSourceResultWhenTheMonthHasAConfirmedRelease() {
        MetricDefinition definition = definition();
        MetricResult pinned = result(111L, "2026-11", 11L,
                LocalDate.of(2026, 11, 30), 110);
        when(definitions.require(1L, "manufacturing", "REV", null)).thenReturn(definition);
        when(mapper.selectOne(any())).thenReturn(pinned);
        when(datasets.version(11L, 1L)).thenReturn(new DatasetVersionVO(
                11L, 1L, "Sales", "v11", "PUBLISHED", pinned.getAsOf(), 1L,
                "tester", null, "sales", List.of()));
        when(datasets.periods(1L)).thenReturn(new DatasetPeriodsVO(
                List.of("2026-11"), "2026-11",
                List.of(period("2026-11", 11L, LocalDate.of(2026, 11, 30)))));
        doThrow(new IllegalArgumentException("select the published monthly release, not a source table"))
                .when(datasets).requireReleaseIdentity(eq(1L), any());

        assertThrows(IllegalArgumentException.class, () -> service.series(1L, "manufacturing", "REV",
                List.of("2026-11"), 111L));
    }

    private static DatasetPeriodVO period(String period, long versionId, LocalDate asOf) {
        return new DatasetPeriodVO(period, asOf, versionId, "v" + versionId, 1L, 1,
                List.of(new DatasetPeriodVO.PublishedVersion(versionId, "v" + versionId, asOf, 1L)));
    }

    private static MetricDefinition definition() {
        MetricDefinition definition = new MetricDefinition();
        definition.setId(1L);
        definition.setMetricCode("REV");
        definition.setVersion("1.0.0");
        definition.setFormula("sum(net_revenue)");
        definition.setUnit("CNY");
        return definition;
    }

    private static MetricResult result(long id, String period, long versionId, LocalDate asOf,
                                       int value) {
        MetricResult result = new MetricResult();
        result.setId(id);
        result.setTenantId(1L);
        result.setPackCode("manufacturing");
        result.setMetricCode("REV");
        result.setMetricVersion("1.0.0");
        result.setDatasetVersionId(versionId);
        result.setPeriod(period);
        result.setAsOf(asOf);
        result.setScopeType(MetricResultService.SCOPE_ALL);
        result.setValue(BigDecimal.valueOf(value));
        result.setUnit("CNY");
        result.setFormulaSnapshot("sum(net_revenue)");
        result.setDeleteFlag(false);
        return result;
    }

    @Test
    void currentTrendRejectsRetiredMetricDefinitions() {
        MetricDefinition legacy = definition();
        legacy.setKind("LEGACY");
        when(definitions.require(1L, "manufacturing", "REV", null)).thenReturn(legacy);

        assertThrows(IllegalArgumentException.class, () -> service.series(1L, "manufacturing", "REV",
                List.of("2026-11"), null));
    }

    @Test
    void performancePushesTheMetricCodeFilterIntoTheQuery() {
        when(datasets.version(10L, 1L)).thenReturn(new DatasetVersionVO(
                10L, 1L, "Sales", "v10", "PUBLISHED", LocalDate.of(2026, 10, 31), 1L,
                "tester", null, "sales", List.of()));
        when(definitions.definitions(1L, "manufacturing")).thenReturn(List.of(definition()));
        when(mapper.selectList(any())).thenReturn(List.of(
                result(109L, "2026-10", 10L, LocalDate.of(2026, 10, 31), 100)));

        service.performance(1L, "manufacturing", 10L, "2026-10",
                MetricResultService.SCOPE_ALL, null, "REV");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<MetricResult>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).selectList(captor.capture());
        AbstractWrapper<?, ?, ?> wrapper = (AbstractWrapper<?, ?, ?>) captor.getValue();
        assertTrue(wrapper.getSqlSegment().contains("metric_code"),
                "metricCode must be filtered by the query, not in memory");
        assertTrue(wrapper.getParamNameValuePairs().containsValue("REV"));
    }

    @Test
    void detailDoesNotExposeAResultOutsideTheTenant() {
        when(mapper.selectOne(any())).thenReturn(null);

        assertThrows(IllegalArgumentException.class, () -> service.detail(99L, 2L));
    }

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
