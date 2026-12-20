package com.buukle.agent.insight.module.report;

import com.buukle.agent.insight.module.action.service.ActionService;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.knowledge.service.KnowledgeService;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import com.buukle.agent.insight.module.report.dto.ReportCompareVO;
import com.buukle.agent.insight.module.report.dto.ReportCreateDTO;
import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.mapper.ReportMapper;
import com.buukle.agent.insight.module.report.service.ReportService;
import com.buukle.agent.insight.module.report.service.ReportTemplateService;
import com.buukle.agent.insight.pack.PackBindingService;
import com.buukle.agent.insight.pack.PackRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReportServiceTest {

    private final ReportMapper reportMapper = mock(ReportMapper.class);
    private final ReportService service = new ReportService(reportMapper,
            mock(DatasetService.class), mock(MetricResultService.class),
            mock(FindingService.class), mock(ActionService.class),
            mock(ReportTemplateService.class), mock(PackBindingService.class),
            mock(PackRegistry.class), mock(KnowledgeService.class), new ObjectMapper());

    @Test
    void rejectsAnExplicitlyClearedOutlineBeforeFallingBackToDefaultsOrATemplate() {
        for (Long templateId : java.util.Arrays.asList(null, 14L)) {
            for (List<String> sections : List.of(List.<String>of(), List.of("  "))) {
                var request = new ReportCreateDTO("2026-11", 31L, "ALL", templateId, sections, null);
                var error = assertThrows(IllegalArgumentException.class,
                        () -> service.create(request, 1L, 2L, "author"));
                assertEquals("at least one report section is required", error.getMessage());
            }
        }
    }

    private static final String DEFINITION = """
            "packCode":"sales","metricVersion":"v1","scopeType":"ALL","unit":"CNY",
            "formulaSnapshot":"sum(revenue)","status":"COMPUTED"
            """;

    @Test
    void comparesMetricSnapshots() {
        Report base = report(1L, "2026-09",
                "{\"datasetVersion\":\"v1\",\"template\":{\"name\":\"Monthly\",\"version\":1},"
                        + "\"metrics\":[{\"code\":\"REV\",\"value\":100," + DEFINITION + "}],\"findings\":[{}]}");
        Report target = report(2L, "2026-10",
                "{\"datasetVersion\":\"v1\",\"template\":{\"name\":\"Monthly\",\"version\":2},"
                        + "\"metrics\":[{\"code\":\"REV\",\"value\":150," + DEFINITION + "}],\"findings\":[]}");
        when(reportMapper.selectOne(any())).thenReturn(target, base);

        ReportCompareVO compare = service.compare(2L, 1L, 1L);

        assertEquals(1, compare.metrics().size());
        assertEquals("REV", compare.metrics().get(0).code());
        assertEquals(0, compare.metrics().get(0).base().compareTo(java.math.BigDecimal.valueOf(100)));
        assertEquals(0, compare.metrics().get(0).target().compareTo(java.math.BigDecimal.valueOf(150)));
        assertEquals(0, compare.metrics().get(0).delta().compareTo(java.math.BigDecimal.valueOf(50)));
        assertEquals(1, compare.baseFindingCount());
        assertEquals(0, compare.targetFindingCount());
    }

    @Test
    void sameCodeWithDifferentOrUnknownDefinitionKeepsBothAmountsWithoutADelta() {
        String snapshot = "{\"metrics\":[{\"code\":\"REV\",\"value\":%s,%s}]}";
        for (String changed : List.of(DEFINITION.replace("v1", "v2"), DEFINITION.replace("sales", "retail"),
                DEFINITION.replace("CNY", "RATIO"), DEFINITION.replace("revenue", "net"),
                DEFINITION.replace("ALL", "DEPT"), DEFINITION + ",\"scopeKey\":\"region\"",
                "\"unit\":\"CNY\"")) {
            Report base = report(1L, "2026-09", snapshot.formatted(100, DEFINITION));
            Report target = report(2L, "2026-10", snapshot.formatted(150, changed));
            when(reportMapper.selectOne(any())).thenReturn(target, base);
            var row = service.compare(2L, 1L, 1L).metrics().getFirst();
            assertEquals(100, row.base().intValueExact());
            assertEquals(150, row.target().intValueExact());
            assertNull(row.delta(), changed);
            assertEquals(ReportCompareVO.Reason.INCOMPARABLE_DEFINITION, row.reason());
        }
    }

    @Test
    void comparisonPreservesMissingRowsAndExactDecimalDifferencesWithoutImputingZero() {
        String snapshot = """
                {"metrics":[{"code":"REV","value":%s,%s},
                            {"code":"COST","value":null,"status":"MISSING_INPUT"},
                            {"code":"RATE","value":%s,%s}]}
                """;
        Report base = report(1L, "2026-09", snapshot.formatted("1000000000000.01", DEFINITION, 0, DEFINITION));
        Report target = report(2L, "2026-10", snapshot.formatted("1000000000000.010001", DEFINITION, 0,
                DEFINITION.replace("COMPUTED", "NOT_CALCULABLE")));
        when(reportMapper.selectOne(any())).thenReturn(target, base);
        var rows = service.compare(2L, 1L, 1L).metrics();
        assertEquals("0.000001", rows.get(0).delta().toPlainString());
        assertEquals(ReportCompareVO.Reason.MISSING_VALUE, rows.get(1).reason());
        assertNull(rows.get(1).base());
        assertNull(rows.get(1).target());
        assertNull(rows.get(1).delta());
        assertEquals(0, rows.get(2).base().intValueExact());
        assertNull(rows.get(2).target());
        assertNull(rows.get(2).delta());
    }

    @Test
    void historicalReportsKeepTheirContentWithoutFabricatingResultIdsOrExportingRows() {
        var legacy = report(8L, "2026-10", """
                {"datasetVersion":"v1","metrics":[{"code":"REV","value":347,"unit":"CNY"}],
                 "findings":[{"objectKey":"PRIVATE-ORDER"}]}
                """);
        when(reportMapper.selectOne(any())).thenReturn(legacy);
        assertEquals(legacy.getJsonBody(), service.get(8L, 1L).jsonBody());
        var fallback = service.html(8L, 1L);
        assertTrue(fallback.contains("347") && fallback.contains("CNY"));
        assertFalse(fallback.contains("PRIVATE-ORDER") || fallback.contains("resultId"));
        legacy.setHtmlBody("<p>Original report 347 CNY</p>");
        assertEquals(legacy.getHtmlBody(), service.html(8L, 1L));
    }

    @Test
    void exportsAnOptionalReporterWithoutChangingTheSavedSnapshot() {
        var legacy = report(9L, "2026-10",
                "{\"datasetVersion\":\"v1\",\"metrics\":[{\"code\":\"REV\",\"value\":347}]}\n");
        legacy.setHtmlBody("<!doctype html><html><body><h1>Saved snapshot</h1></body></html>");
        when(reportMapper.selectOne(any())).thenReturn(legacy);

        String saved = service.html(9L, 1L);
        String signed = service.html(9L, 1L, "A & <B>");

        assertEquals(saved, service.html(9L, 1L));
        assertTrue(signed.contains("汇报人：A &amp; &lt;B&gt;"));
        assertTrue(signed.contains("data-report-export=\"reporter\""));
        assertFalse(legacy.getHtmlBody().contains("汇报人"));
    }

    @Test
    void blankReporterKeepsTheSavedHtmlByteForByte() {
        var legacy = report(10L, "2026-10", "{}");
        legacy.setHtmlBody("<p>Saved report</p>");
        when(reportMapper.selectOne(any())).thenReturn(legacy);

        assertEquals(legacy.getHtmlBody(), service.html(10L, 1L, "  "));
        assertEquals(legacy.getHtmlBody(), service.html(10L, 1L, null));
    }

    @Test
    void publishedReviewReplacesOnlyTheDraftStateMarker() {
        Report report = monthlyReport("""
                {"requestId":"00000000-0000-0000-0000-000000000029","period":"2026-11","scope":"ALL",
                 "perspective":"SALES","datasetVersion":"v1","sections":["ORDER_VALUE"],
                 "metrics":[{"code":"AOV","resultId":72,"metricVersion":"1.0","datasetVersionId":31,
                 "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"COMPUTED","value":6939}],
                 "chapters":[{"status":"VERIFIED"}]}
                """);
        report.setHtmlBody("<p data-report-state=\"report\">月报草稿：待核验</p><p>Saved analysis</p>");
        when(reportMapper.selectOne(any())).thenReturn(report);

        service.updateReview(23L, "REVIEWED", 1L, 2L);
        assertTrue(report.getHtmlBody().contains("月报待发布"));
        assertTrue(report.getHtmlBody().contains("Saved analysis"));
        service.updateReview(23L, "PUBLISHED", 1L, 2L);
        assertTrue(report.getHtmlBody().contains("正式版"));
        assertTrue(report.getHtmlBody().contains("Saved analysis"));
    }

    @Test
    void listsReportsWhenDatasetVersionIsMissing() {
        Report report = report(3L, "2026-10", "{}");
        when(reportMapper.selectList(any())).thenReturn(List.of(report));

        var reports = service.list(1L, null);

        assertEquals(1, reports.size());
        assertNull(reports.get(0).datasetVersion());
    }

    @Test
    void refusesReviewWhenASelectedBudgetChapterHasMissingFacts() {
        Report report = monthlyReport("""
                {"requestId":"00000000-0000-0000-0000-000000000027","period":"2026-11","scope":"ALL",
                 "perspective":"SALES","datasetVersion":"v1","sections":["ORDER_VALUE","REVENUE_AND_BUDGET"],
                 "metrics":[{"code":"AOV","resultId":72,"metricVersion":"1.0","datasetVersionId":31,
                 "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"COMPUTED","value":6939},
                 {"code":"SALES_REVENUE_ATTAINMENT","resultId":73,"metricVersion":"1.0","datasetVersionId":31,
                 "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"MISSING_INPUT"}],
                 "chapters":[{"status":"VERIFIED"},{"status":"MISSING_INPUT","error":"MISSING_INPUT:SALES_REVENUE_ATTAINMENT"}]}
                """);
        when(reportMapper.selectOne(any())).thenReturn(report);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.updateReview(23L, "REVIEWED", 1L, 2L));

        assertEquals("REPORT_NOT_READY:MISSING_REQUIRED_FACT", error.getMessage());
        verify(reportMapper, never()).updateById(org.mockito.ArgumentMatchers.any(Report.class));
    }

    @Test
    void publishingRequiresReviewAndRechecksTheSameReadySnapshot() {
        Report report = monthlyReport("""
                {"requestId":"00000000-0000-0000-0000-000000000028","period":"2026-11","scope":"ALL",
                 "perspective":"SALES","datasetVersion":"v1","sections":["ORDER_VALUE"],
                 "metrics":[{"code":"AOV","resultId":72,"metricVersion":"1.0","datasetVersionId":31,
                 "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"COMPUTED","value":6939}],
                 "chapters":[{"status":"VERIFIED"}]}
                """);
        when(reportMapper.selectOne(any())).thenReturn(report);

        IllegalArgumentException bypass = assertThrows(IllegalArgumentException.class,
                () -> service.updateReview(23L, "PUBLISHED", 1L, 2L));
        assertEquals("REPORT_NOT_REVIEWED", bypass.getMessage());

        service.updateReview(23L, "REVIEWED", 1L, 2L);
        assertEquals("REVIEWED", report.getReviewStatus());
        service.updateReview(23L, "PUBLISHED", 1L, 2L);
        assertEquals("PUBLISHED", report.getReviewStatus());
        verify(reportMapper, org.mockito.Mockito.times(2)).updateById(report);
    }

    private static Report monthlyReport(String body) {
        Report report = report(23L, "2026-11", body);
        report.setDatasetVersionId(31L);
        report.setScope("ALL");
        report.setStatus("DRAFT");
        report.setReviewStatus("DRAFT");
        return report;
    }

    private static Report report(Long id, String period, String body) {
        Report report = new Report();
        report.setId(id);
        report.setTenantId(1L);
        report.setPeriod(period);
        report.setJsonBody(body);
        return report;
    }
}
