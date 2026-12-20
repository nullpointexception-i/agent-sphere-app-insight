package com.buukle.agent.insight.it;

import com.buukle.agent.insight.module.dataset.dto.FieldMappingVO;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.dataset.service.FieldMappingService;
import com.buukle.agent.insight.module.datasource.service.ExcelImportService;
import com.buukle.agent.insight.module.metric.controller.PackMetricController;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import com.buukle.agent.insight.module.report.controller.ReportController;
import com.buukle.agent.insight.pack.PackActivationService;
import com.buukle.agent.insight.security.dto.AsClaims;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Run with INSIGHT_IT=true and an isolated PostgreSQL database. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "spring.ai.mcp.server.enabled=false")
@EnabledIfEnvironmentVariable(named = "INSIGHT_IT", matches = "true")
@Transactional
class MetricReportIdentityIT {
    private static final String METRICS = "/api/v1/insight/pack-metrics";
    private static final String REPORTS = "/api/v1/insight/reports";
    private static final String PACK = "manufacturing";
    private static final String MONTH = "2026-10";
    private static final Long TENANT = 901L;
    private static final AsClaims CLAIMS = claims(TENANT);

    @Autowired private PackActivationService activation;
    @Autowired private ExcelImportService imports;
    @Autowired private DatasetService datasets;
    @Autowired private FieldMappingService mappings;
    @Autowired private PackMetricController metrics;
    @Autowired private MetricResultService snapshots;
    @Autowired private ReportController reports;
    @Autowired private ObjectMapper json;
    private MockMvc api;

    @BeforeEach
    void setup() {
        api = MockMvcBuilders.standaloneSetup(metrics, reports)
                .setMessageConverters(new StringHttpMessageConverter(),
                        new MappingJackson2HttpMessageConverter(json)).build();
        activation.activate(TENANT, PACK, null, CLAIMS.userId(), CLAIMS.username());
    }

    @Test
    void reportUsesTheCheckedResultEvenWhenAnotherVersionExists() throws Exception {
        long original = publish(123);
        var checked = execute(original, "SALES_REVENUE");
        assertThat(checked.path("value").intValue()).isEqualTo(109);
        long corrected = publish(987);
        var revised = execute(corrected, "SALES_REVENUE");
        assertThat(revised.path("value").intValue()).isEqualTo(873);

        var first = create(original, checked.path("id").longValue());
        var metric = json.readTree(first.path("jsonBody").textValue()).path("metrics").get(0);
        assertThat(metric.path("resultId")).isEqualTo(checked.path("id"));
        assertThat(metric.path("code").asText()).isEqualTo("SALES_REVENUE");
        assertThat(metric.path("value").intValue()).isEqualTo(109);
        assertThat(metric.path("unit").asText()).isEqualTo("CNY");
        assertThat(metric.path("metricVersion")).isEqualTo(checked.path("metricVersion"));
        assertThat(metric.path("scopeType").asText()).isEqualTo("ALL");
        assertThat(metric.path("period").asText()).isEqualTo(MONTH);
        assertThat(metric.path("asOf")).isEqualTo(checked.path("asOf"));
        assertThat(metric.path("datasetVersionId").longValue()).isEqualTo(original);
        assertThat(metric.path("formulaSnapshot").asText()).isEqualTo("round((sumPaid(gross_gmv) - sumPaid(refund_amount)) / 1.13, 0)");
        String preview = html(first);
        assertThat(preview).containsPattern("SALES_REVENUE</td><td>109(?:\\.0+)?</td><td>CNY")
                .doesNotContain("PRIVATE-ORDER");
        var second = create(corrected, revised.path("id").longValue());
        assertThat(html(second)).containsPattern("SALES_REVENUE</td><td>873(?:\\.0+)?</td><td>CNY")
                .doesNotContain("PRIVATE-ORDER");
        assertThat(html(first)).isEqualTo(preview);
    }

    @Test
    void performanceAndOnlineDetailUseTheOriginalResultDespiteLaterExecutions() throws Exception {
        long version = publish(238);
        var original = execute(version, "SALES_REVENUE");
        var revised = execute(publish(554), "SALES_REVENUE");
        var response = api.perform(get(METRICS + "/performance").requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)
                        .param("packCode", PACK).param("period", MONTH)
                        .param("datasetVersionId", String.valueOf(version)))
                .andExpect(status().isOk()).andReturn().getResponse();
        var cards = json.readTree(response.getContentAsByteArray()).path("data");
        assertThat(cards.size()).isEqualTo(1);
        assertThat(cards.get(0).path("id")).isEqualTo(original.path("id"));
        var detail = api.perform(get(METRICS + "/results/{id}", original.path("id").longValue())
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS))
                .andExpect(status().isOk()).andReturn().getResponse();
        var result = json.readTree(detail.getContentAsByteArray()).path("data");
        assertThat(result).isEqualTo(cards.get(0));
        assertThat(result.path("value").intValue()).isEqualTo(211);
        assertThat(result.path("formulaSnapshot").asText()).isEqualTo("round((sumPaid(gross_gmv) - sumPaid(refund_amount)) / 1.13, 0)");
        assertThat(result.path("basis").path("rowCount").intValue()).isEqualTo(1);
        assertThat(result.path("basis").path("inputs").path("gross_gmv").intValue()).isEqualTo(238);
        assertThat(result.toString()).doesNotContain("PRIVATE-ORDER");
        api.perform(get(METRICS + "/results/{id}", revised.path("id").longValue())
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(902L)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void previewAndDownloadIncludeEvidenceAndExplainMissingValuesWithoutRawRows() throws Exception {
        long version = publish(170);
        var checked = execute(version, "SALES_REVENUE");
        var missing = execute(version, "AOV");
        var report = create(version, checked.path("id").longValue(), missing.path("id").longValue());
        var facts = json.readTree(report.path("jsonBody").textValue()).path("metrics");
        assertThat(facts.get(6).path("status").asText()).isEqualTo("MISSING_INPUT");
        assertThat(facts.get(6).path("reason").asText()).contains("order_no");
        assertThat(facts.get(6).path("resultId")).isEqualTo(missing.path("id"));
        assertThat(facts.get(2).path("status").asText()).isEqualTo("NOT_EXECUTED");
        assertThat(facts.get(2).path("resultId").isNull()).isTrue();
        String preview = html(report);
        assertThat(preview).contains("#" + checked.path("id").asText(), "150", "CNY", "round((sumPaid(gross_gmv) - sumPaid(refund_amount)) / 1.13, 0)",
                "2026-10-01", "ALL", "MISSING_INPUT", "order_no", "NOT_EXECUTED")
                .doesNotContain("PRIVATE-ORDER", "Amount", "Order");
        assertThat(html(report)).isEqualTo(preview);
    }

    @Test
    void rejectsConflictingRequestsAndDoesNotFallBackToAnotherResult() throws Exception {
        long version = publish(12);
        var checked = execute(version, "SALES_REVENUE");
        long id = checked.path("id").longValue();
        long other = publish(16);
        execute(other, "SALES_REVENUE");
        var report = create(version, id);
        var submitted = request(version, id);
        for (var invalid : List.of(request(other, id), submitted.replace(MONTH, "2026-09"),
                submitted.replace("ALL", "DEPT"), request(version), request(version, id, id))) {
            api.perform(post(REPORTS).requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)
                            .contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest());
        }
        var otherTenant = claims(902L);
        api.perform(post(REPORTS).requestAttr(AsClaims.REQUEST_ATTRIBUTE, otherTenant)
                        .contentType(MediaType.APPLICATION_JSON).content(submitted))
                .andExpect(status().isBadRequest());
        api.perform(get(REPORTS + "/{id}/html", report.path("id").longValue())
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, otherTenant))
                .andExpect(status().isBadRequest());
    }

    @Test
    void openingTheTrendDoesNotGenerateNewResultsOrReplaceTheSelectedMonth() throws Exception {
        long version = publish(265);
        var checked = execute(version, "SALES_REVENUE");
        execute(publish(851), "SALES_REVENUE");
        var response = api.perform(post(METRICS + "/SALES_REVENUE/series").requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"packCode":"manufacturing","periods":["2026-09","2026-10"],"resultId":%d}
                                """.formatted(checked.path("id").longValue())))
                .andExpect(status().isOk()).andReturn().getResponse();
        var points = json.readTree(response.getContentAsByteArray()).path("data").path("points");
        assertThat(points.get(0).path("value").isNull()).isTrue();
        assertThat(points.get(1).path("value").intValue()).isEqualTo(235);
        assertThat(points.get(1).path("datasetVersionId").longValue()).isEqualTo(version);
        var history = api.perform(get(METRICS + "/results").requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)
                        .param("packCode", PACK).param("period", MONTH).param("metricCode", "SALES_REVENUE"))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(json.readTree(history.getContentAsByteArray()).path("data").size()).isEqualTo(2);
    }

    @Test
    void oldGenerationRequestUsesSavedResultsAndDoesNotExportOrderLevelFindings() throws Exception {
        long version = publish(-39);
        var checked = execute(version, "SALES_REVENUE");
        mappings.replace(version, TENANT, List.of(
                new FieldMappingVO("contribution", "Amount", "Amount", "NUMBER", "CNY", false),
                new FieldMappingVO("order_line", "Order", "Order", "TEXT", null, false)));
        var response = api.perform(post(REPORTS).requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"period":"2026-10","datasetVersionId":%d}
                                """.formatted(version)))
                .andExpect(status().isOk()).andReturn().getResponse();
        var report = json.readTree(response.getContentAsByteArray()).path("data");
        var body = json.readTree(report.path("jsonBody").textValue());
        assertThat(body.path("metrics").get(0).path("resultId")).isEqualTo(checked.path("id"));
        assertThat(body.path("findings").size()).isEqualTo(1);
        assertThat(html(report)).contains("-35", "D01").doesNotContain("PRIVATE-ORDER");
    }

    @Test
    void ratioSnapshotPreservesOperandsAndDistinguishesZeroFromMissingInput() throws Exception {
        long version = publish(0);
        mappings.replace(version, TENANT, List.of(
                new FieldMappingVO("gross_gmv", "Amount", "Amount", "NUMBER", "CNY", false),
                new FieldMappingVO("refund_amount", "Amount", "Amount", "NUMBER", "CNY", false)));
        var revenue = execute(version, "SALES_REVENUE");
        var rate = execute(version, "REFUND_RATE");
        assertThat(revenue.path("value").decimalValue()).isZero();
        assertThat(revenue.path("status").asText()).isEqualTo("COMPUTED");
        assertThat(rate.path("value").isNull()).isTrue();
        assertThat(rate.path("status").asText()).isEqualTo("NOT_CALCULABLE");
        assertThat(rate.path("numerator").isNumber()).isTrue();
        assertThat(rate.path("denominator").isNumber()).isTrue();
        assertThat(rate.path("denominator").decimalValue()).isZero();
        var report = create(version, revenue.path("id").longValue(), rate.path("id").longValue());
        var metric = json.readTree(report.path("jsonBody").textValue()).path("metrics").get(7);
        assertThat(metric.path("numerator").isNumber()).isTrue();
        assertThat(metric.path("denominator").isNumber()).isTrue();
        assertThat(html(report)).contains("ZERO_DENOMINATOR", "CNY");
    }

    @Test
    void sameCodeInOtherScopesOrDefinitionsCannotDisplaceTheCheckedCompanyResult() throws Exception {
        long version = publish(159);
        var checked = execute(version, "SALES_REVENUE");
        for (String incompatible : List.of("scope", "month", "asOf", "formula", "version", "tenant")) {
            var result = new MetricResult();
            result.setTenantId(incompatible.equals("tenant") ? 902L : TENANT);
            result.setPackCode(PACK);
            result.setMetricCode("SALES_REVENUE");
            result.setMetricVersion(incompatible.equals("version") ? "0.1" : checked.path("metricVersion").asText());
            result.setPeriod(incompatible.equals("month") ? "2026-09" : MONTH);
            result.setAsOf(java.time.LocalDate.parse(incompatible.equals("asOf")
                    ? "2026-10-15" : checked.path("asOf").asText()));
            result.setDatasetVersionId(version);
            result.setScopeType(incompatible.equals("scope") ? "DEPT" : "ALL");
            result.setScopeKey(incompatible.equals("scope") ? "sales" : null);
            result.setFormulaSnapshot(incompatible.equals("formula") ? "sum(other)" : "round((sumPaid(gross_gmv) - sumPaid(refund_amount)) / 1.13, 0)");
            result.setValue(java.math.BigDecimal.valueOf(820));
            result.setUnit("CNY");
            var other = snapshots.save(result);
            api.perform(post(REPORTS).requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)
                            .contentType(MediaType.APPLICATION_JSON).content(request(version, other.getId())))
                    .andExpect(status().isBadRequest());
        }
        var response = api.perform(get(METRICS + "/performance").requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)
                        .param("packCode", PACK).param("period", MONTH)
                        .param("datasetVersionId", String.valueOf(version)))
                .andExpect(status().isOk()).andReturn().getResponse();
        var cards = json.readTree(response.getContentAsByteArray()).path("data");
        assertThat(cards.size()).isEqualTo(1);
        assertThat(cards.get(0).path("id")).isEqualTo(checked.path("id"));
        assertThat(cards.get(0).path("value").intValue()).isEqualTo(141);
    }

    @Test
    void downloadedRatiosUseTheSamePercentageAsCardsWithoutChangingTheRawFact() throws Exception {
        long version = publish(15);
        mappings.replace(version, TENANT, List.of(
                new FieldMappingVO("gross_gmv", "Total", "Total", "NUMBER", "CNY", false),
                new FieldMappingVO("refund_amount", "Amount", "Amount", "NUMBER", "CNY", false)));
        var rate = execute(version, "REFUND_RATE");
        var report = create(version, rate.path("id").longValue());
        var metric = json.readTree(report.path("jsonBody").textValue()).path("metrics").get(7);
        assertThat(metric.path("value").decimalValue()).isEqualByComparingTo("0.833333");
        assertThat(html(report)).contains("83.33%", "RATIO");
    }

    @Test
    void legacySheetWithCostLikeMappingsIsNotAConfirmedManufacturingSource() throws Exception {
        long legacy = publish(4200);
        mappings.replace(legacy, TENANT, List.of(
                new FieldMappingVO("material_cost", "Amount", "Material", "NUMBER", "CNY", false),
                new FieldMappingVO("labor_cost", "Total", "Labor", "NUMBER", "CNY", false),
                new FieldMappingVO("manufacturing_overhead", "Total", "Overhead", "NUMBER", "CNY", false)));
        for (String code : List.of("DIRECT_COST", "GROSS_MARGIN")) {
            api.perform(post(METRICS + "/{code}/execute", code).requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)
                            .param("packCode", PACK).param("period", MONTH).param("datasetVersionId", Long.toString(legacy)))
                    .andExpect(status().isBadRequest());
            api.perform(post(METRICS + "/{code}/execute-auto", code).requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)
                            .param("packCode", PACK).param("period", MONTH))
                    .andExpect(status().isBadRequest());
        }
    }

    private JsonNode execute(long version, String code) throws Exception {
        var response = api.perform(post(METRICS + "/{code}/execute", code)
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)
                        .param("packCode", PACK).param("period", MONTH)
                        .param("datasetVersionId", String.valueOf(version)))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).path("data");
    }

    private JsonNode create(long version, long... resultIds) throws Exception {
        var response = api.perform(post(REPORTS).requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)
                        .contentType(MediaType.APPLICATION_JSON).content(request(version, resultIds)))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).path("data");
    }

    private static String request(long version, long... resultIds) {
        return """
                {"period":"2026-10","datasetVersionId":%d,"scope":"ALL","sections":["METRICS"],
                 "packCode":"manufacturing","metricResultIds":%s}
                """.formatted(version, java.util.Arrays.toString(resultIds));
    }

    private String html(JsonNode report) throws Exception {
        return api.perform(get(REPORTS + "/{id}/html", report.path("id").longValue())
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private long publish(int revenue) throws Exception {
        try (var workbook = new XSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Sales");
            var header = sheet.createRow(0);
            header.createCell(0).setCellValue("Amount");
            header.createCell(1).setCellValue("Refund");
            header.createCell(2).setCellValue("Order");
            header.createCell(3).setCellValue("Total");
            var row = sheet.createRow(1);
            row.createCell(0).setCellValue(revenue);
            row.createCell(1).setCellValue(0);
            row.createCell(2).setCellValue("PRIVATE-ORDER");
            row.createCell(3).setCellValue(18);
            workbook.write(bytes);
            var source = imports.importWorkbook(bytes.toByteArray(), "orders.xlsx", "Orders", "Sales",
                    MONTH, TENANT, CLAIMS.userId(), CLAIMS.username());
            var version = source.datasetVersionId();
            mappings.replace(version, TENANT, List.of(
                    new FieldMappingVO("gross_gmv", "Amount", "Amount", "NUMBER", "CNY", false),
                    new FieldMappingVO("refund_amount", "Refund", "Refund", "NUMBER", "CNY", false)));
            return datasets.publish(version, TENANT).id();
        }
    }

    private static AsClaims claims(long tenantId) {
        return new AsClaims(true, 1L, "reviewer", tenantId, "tenant", "ACTIVE",
                List.of("ANALYST"), Instant.now().plusSeconds(600));
    }
}
