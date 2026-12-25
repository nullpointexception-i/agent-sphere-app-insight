package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.dataset.dto.LedgerAggregate;
import com.buukle.agent.insight.module.dataset.dto.LedgerGroup;
import com.buukle.agent.insight.module.dataset.mapper.LedgerRowMapper;
import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Frozen-version fact reading: dual sheet keys, bound filters and null-on-empty (ticket 01). */
class LedgerFactReaderTest {

    private static final long TENANT = 1L;
    private static final long VERSION = 55L;
    private static final String MONTH = "2026-10";

    private LedgerRowMapper rows;
    private LedgerReleaseService releases;
    private LedgerFactReader reader;

    @BeforeEach
    void setUp() {
        PackRegistry registry = new PackRegistry(new DefaultResourceLoader());
        registry.load();
        PackManifest manifest = registry.require("operations-ledger");
        rows = mock(LedgerRowMapper.class);
        releases = mock(LedgerReleaseService.class);
        when(releases.monthSources(TENANT, MONTH)).thenReturn(Map.of("inventory_snapshot", VERSION,
                "energy_consumption", VERSION));
        reader = new LedgerFactReader(TENANT, manifest, rows, releases, new ObjectMapper());
    }

    @Test
    void resolvesVersionBySheetNameOrObjectType() {
        when(rows.aggregateVersions(eq(TENANT), any(), eq("结存金额_元"), isNull(), isNull()))
                .thenReturn(new LedgerAggregate(2, new BigDecimal("250000"), 2L));
        assertThat(reader.sum("月末库存快照", "结存金额_元", MONTH)).isEqualByComparingTo("250000");
        assertThat(reader.sum("inventory_snapshot", "结存金额_元", MONTH)).isEqualByComparingTo("250000");
    }

    @Test
    void emptyOrNonNumericInputStaysNull() {
        when(rows.aggregateVersions(eq(TENANT), any(), anyString(), isNull(), isNull()))
                .thenReturn(new LedgerAggregate(0, BigDecimal.ZERO, 0L));
        assertThat(reader.sum("inventory_snapshot", "结存金额_元", MONTH)).isNull();
        when(rows.aggregateVersions(eq(TENANT), any(), anyString(), isNull(), isNull()))
                .thenReturn(new LedgerAggregate(3, BigDecimal.ZERO, 0L));
        assertThat(reader.sum("inventory_snapshot", "结存金额_元", MONTH)).isNull();
    }

    @Test
    void declaredFilterIsBoundIntoTheAggregate() {
        when(rows.aggregateVersions(eq(TENANT), any(), eq("费用_元"), eq("能源类型"), eq("电")))
                .thenReturn(new LedgerAggregate(4, new BigDecimal("320000"), 4L));
        ReportChapterComposer.FactFilter filter = new ReportChapterComposer.FactFilter("能源类型", "电");
        assertThat(reader.sum("energy_consumption", "费用_元", MONTH, filter))
                .isEqualByComparingTo("320000");
        verify(rows).aggregateVersions(TENANT, List.of(VERSION), "费用_元", "能源类型", "电");
    }

    @Test
    void groupedReadsCarryTheFilterToo() {
        when(rows.groupSumVersions(eq(TENANT), any(), eq("产线编码"), eq("费用_元"),
                eq("能源类型"), eq("电")))
                .thenReturn(List.of(new LedgerGroup("L1", new BigDecimal("320000"))));
        ReportChapterComposer.FactFilter filter = new ReportChapterComposer.FactFilter("能源类型", "电");
        List<ReportChapterComposer.Group> groups =
                reader.groupSum("energy_consumption", "产线编码", "费用_元", MONTH, filter);
        assertThat(groups).hasSize(1);
        assertThat(groups.get(0).value()).isEqualByComparingTo("320000");
    }

    @Test
    void unknownSheetKeyReadsNothing() {
        assertThat(reader.sum("no_such_sheet", "字段", MONTH)).isNull();
        verifyNoInteractions(rows);
    }
}
