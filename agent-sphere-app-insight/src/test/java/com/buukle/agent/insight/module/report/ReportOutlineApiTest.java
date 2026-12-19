package com.buukle.agent.insight.module.report;

import com.buukle.agent.insight.config.AsChapterProperties;
import com.buukle.agent.insight.config.AsOutlineProperties;
import com.buukle.agent.insight.config.AsProperties;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.FieldMappingMapper;
import com.buukle.agent.insight.module.dataset.mapper.PaidSalesMapper;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.dataset.service.FieldMappingService;
import com.buukle.agent.insight.module.dataset.service.SalesGroupingService;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import com.buukle.agent.insight.module.report.controller.OutlineSuggestionController;
import com.buukle.agent.insight.module.report.controller.ReportOutlineController;
import com.buukle.agent.insight.module.report.mapper.ReportTemplateMapper;
import com.buukle.agent.insight.module.report.service.AsCallerClient;
import com.buukle.agent.insight.module.report.service.AsOutlineClient;
import com.buukle.agent.insight.module.report.service.OutlineSuggestionService;
import com.buukle.agent.insight.module.report.service.ReportOutlineService;
import com.buukle.agent.insight.module.report.service.ReportTemplateService;
import com.buukle.agent.insight.security.AsAuthFilter;
import com.buukle.agent.insight.security.dto.AsClaims;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReportOutlineApiTest {

    private final DatasetVersionMapper versions = mock(DatasetVersionMapper.class);
    private final DatasetService datasets = new DatasetService(mock(DatasetMapper.class), versions,
            mock(com.buukle.agent.insight.module.dataset.service.MonthlyReleaseService.class));
    private final SalesGroupingService sales = new SalesGroupingService(
            new FieldMappingService(mock(FieldMappingMapper.class), versions), mock(PaidSalesMapper.class));
    private final MetricResultService metricResults = mock(MetricResultService.class);
    private final MockMvc api = MockMvcBuilders.standaloneSetup(
                    new ReportOutlineController(new ReportOutlineService(datasets, sales,
                            metricResults)))
            .addFilters(new AsAuthFilter(role -> new AsClaims(true, 7L, "writer", 9L, "tenant",
                    "ACTIVE", List.of(role), Instant.MAX)))
            .build();

    @Test
    void listsOnlyTheThreeMonthlyPerspectivesInDefaultChapterOrder() throws Exception {
        api.perform(get("/api/v1/insight/reports/perspectives").header("Authorization", "Bearer VIEWER"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"code":0,"message":"ok","data":[
                          {"code":"ENTERPRISE","sections":["OPERATIONS_OVERVIEW","PROFIT_BREAKDOWN",
                            "BUDGET_ATTAINMENT","ORDERS_AND_USERS","INVENTORY_AND_FULFILLMENT","KEY_CHANGES"]},
                          {"code":"SALES","sections":["REVENUE_AND_BUDGET","ORDER_VALUE",
                            "REFUNDS_AND_REPURCHASE","PRODUCT_CONTRIBUTION","SALES_REVIEW"]},
                          {"code":"MANUFACTURING","sections":["COST_OVERVIEW","COST_COMPONENTS",
                            "COST_AND_MARGIN","INVENTORY_AND_PICKING","EXCEPTION_REVIEW"]}
                        ]}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void confirmsSelectedChaptersInOrderWithoutChangingEnterpriseScope() throws Exception {
        when(versions.selectList(any())).thenReturn(List.of(publishedMonth()));

        api.perform(post("/api/v1/insight/reports/outline/confirm")
                        .header("Authorization", "Bearer ANALYST").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"period":"2026-11","datasetVersionId":31,"perspective":"SALES",
                                 "sections":["ORDER_VALUE","PRODUCT_CONTRIBUTION"],"scope":"DEPT"}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"code":0,"message":"ok","data":{"period":"2026-11","datasetVersionId":31,
                         "perspective":"SALES","scope":"ALL","sections":["ORDER_VALUE","PRODUCT_CONTRIBUTION"]}}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void confirmationCarriesThePinnedMetricResultIdsWithoutCreatingAReport() throws Exception {
        when(versions.selectList(any())).thenReturn(List.of(publishedMonth()));

        api.perform(post("/api/v1/insight/reports/outline/confirm")
                        .header("Authorization", "Bearer ANALYST").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"period":"2026-11","datasetVersionId":31,"perspective":"SALES",
                                 "sections":["ORDER_VALUE"],"metricResultIds":[72]}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"data":{"period":"2026-11","datasetVersionId":31,"perspective":"SALES",
                         "scope":"ALL","sections":["ORDER_VALUE"],"metricResultIds":[72]}}
                        """));
    }

    @Test
    void confirmationRejectsAResultThatNoLongerMatchesTheSelectedVersion() throws Exception {
        when(versions.selectList(any())).thenReturn(List.of(publishedMonth()));
        doThrow(new IllegalArgumentException("metric result conflicts with period, version or scope"))
                .when(metricResults).requireCompatible(any(), any(), any(), any(), any());

        api.perform(post("/api/v1/insight/reports/outline/confirm")
                        .header("Authorization", "Bearer ANALYST").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"period":"2026-11","datasetVersionId":31,"perspective":"SALES",
                                 "sections":["ORDER_VALUE"],"metricResultIds":[72]}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void confirmationRejectsDuplicateOrNonPositiveMetricResultIds() throws Exception {
        when(versions.selectList(any())).thenReturn(List.of(publishedMonth()));
        for (String ids : List.of("[0]", "[-1]", "[72,72]")) {
            api.perform(post("/api/v1/insight/reports/outline/confirm")
                            .header("Authorization", "Bearer ANALYST").contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"period":"2026-11","datasetVersionId":31,"perspective":"SALES",
                                     "sections":["ORDER_VALUE"],"metricResultIds":%s}
                                    """.formatted(ids)))
                    .andExpect(status().isBadRequest());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "\"sections\":[\"ORDER_VALUE\"]",
            "\"perspective\":\"OTHER\",\"sections\":[\"ORDER_VALUE\"]",
            "\"perspective\":\"SALES\"",
            "\"perspective\":\"SALES\",\"sections\":[]",
            "\"perspective\":\"SALES\",\"sections\":[null]",
            "\"perspective\":\"SALES\",\"sections\":[\"\"]",
            "\"perspective\":\"SALES\",\"sections\":[\"ORDER_VALUE\",\"ORDER_VALUE\"]",
            "\"perspective\":\"SALES\",\"sections\":[\"COST_OVERVIEW\"]"
    })
    void directSubmissionRequiresAPerspectiveAndDistinctMatchingChapters(String selection) throws Exception {
        when(versions.selectList(any())).thenReturn(List.of(publishedMonth()));
        api.perform(post("/api/v1/insight/reports/outline/confirm")
                        .header("Authorization", "Bearer ANALYST").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"period\":\"2026-11\",\"datasetVersionId\":31," + selection + "}"))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @CsvSource({
            "2026-10,31,2", "2026-11,36,2", "2026-11,31,0", "2026-11,31,", "2026-11,null,2"
    })
    void requiresTheExactPublishedBusinessMonthAndVersionWithRows(String period, String id, Long rows)
            throws Exception {
        DatasetVersion version = publishedMonth();
        version.setRowCount(rows);
        when(versions.selectList(any())).thenReturn(List.of(version));
        api.perform(post("/api/v1/insight/reports/outline/confirm")
                        .header("Authorization", "Bearer ANALYST").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"period":"%s","datasetVersionId":%s,"perspective":"SALES",
                                 "sections":["ORDER_VALUE"]}
                                """.formatted(period, id)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aDepartmentPerspectiveCannotGrantSubmissionRightsOrAccessAnotherTenantsMonth() throws Exception {
        String body = """
                {"period":"2026-11","datasetVersionId":31,"tenantId":99,"perspective":"MANUFACTURING",
                 "sections":["COST_OVERVIEW"]}
                """;
        when(versions.selectList(any())).thenReturn(List.of());
        api.perform(post("/api/v1/insight/reports/outline/confirm")
                        .header("Authorization", "Bearer VIEWER").contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
        api.perform(post("/api/v1/insight/reports/outline/confirm")
                        .header("Authorization", "Bearer ANALYST").contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void explicitlySelectedPublishedVersionIsNotReplacedByTheLargestWorkbook() throws Exception {
        DatasetVersion corrected = publishedMonth();
        corrected.setId(39L);
        corrected.setRowCount(1L);
        corrected.setAsOf(LocalDate.of(2026, 11, 26));
        when(versions.selectList(any())).thenReturn(List.of(publishedMonth(), corrected));
        api.perform(post("/api/v1/insight/reports/outline/confirm")
                        .header("Authorization", "Bearer ANALYST").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"period":"2026-11","datasetVersionId":39,"perspective":"SALES",
                                 "sections":["ORDER_VALUE"]}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"data":{"period":"2026-11","datasetVersionId":39,"scope":"ALL","sections":["ORDER_VALUE"]}}
                        """));
    }

    @ParameterizedTest
    @CsvSource({",false,true,true", "chapter,true,true,true", "outline,false,true,true",
            "outline,true,false,true", "outline,true,true,false"})
    void outlineAccessDoesNotFollowFromChapterAccessOrFromUnconfirmedCallerOrRetentionPolicies(
            String resource, boolean approved, boolean identity, boolean retention) throws Exception {
        when(versions.selectList(any())).thenReturn(List.of(publishedMonth()));
        var json = new ObjectMapper();
        var config = new AsChapterProperties(9L, "provider", "chapter", identity, retention,
                600, java.time.Duration.ofMinutes(15), java.time.Duration.ofSeconds(3));
        var asProperties = new AsProperties("http://127.0.0.1:1", null, null, 60);
        var as = new AsOutlineClient(asProperties, config,
                new AsOutlineProperties(resource, approved, java.time.Duration.ofSeconds(1)),
                new AsCallerClient(asProperties, config, json), json);
        var suggestions = new OutlineSuggestionService(new ReportOutlineService(datasets, sales, metricResults),
                new ReportTemplateService(mock(ReportTemplateMapper.class), json), as, json);
        MockMvcBuilders.standaloneSetup(new OutlineSuggestionController(suggestions))
                .addFilters(new AsAuthFilter(role -> new AsClaims(true, 7L, "writer", 9L, "tenant",
                        "ACTIVE", List.of(role), Instant.MAX))).build()
                .perform(post("/api/v1/insight/reports/outline/suggest")
                        .header("Authorization", "Bearer ANALYST").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"period":"2026-11","datasetVersionId":31,"perspective":"MANUFACTURING",
                                 "instruction":"Move inventory first", "current":{"sections":["COST_OVERVIEW"],
                                 "sectionTitles":{},"salesRankings":[]}}
                                """))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().json("{\"message\":\"AS_NOT_CONFIGURED\"}"));
    }

    private static DatasetVersion publishedMonth() {
        DatasetVersion version = new DatasetVersion();
        version.setTenantId(9L);
        version.setId(31L);
        version.setAsOf(LocalDate.of(2026, 11, 30));
        version.setRowCount(2L);
        version.setStatus("PUBLISHED");
        return version;
    }
}
