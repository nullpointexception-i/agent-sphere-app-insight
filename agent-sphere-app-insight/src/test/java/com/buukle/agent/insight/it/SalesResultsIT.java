package com.buukle.agent.insight.it;

import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.datasource.service.ExcelImportService;
import com.buukle.agent.insight.module.datasource.service.ExcelPreviewService;
import com.buukle.agent.insight.module.metric.controller.PackMetricController;
import com.buukle.agent.insight.module.report.controller.MonthlyReportController;
import com.buukle.agent.insight.module.report.controller.ReportController;
import com.buukle.agent.insight.pack.PackActivationService;
import com.buukle.agent.insight.pack.PackBindingService;
import com.buukle.agent.insight.security.dto.AsClaims;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Replays the confirmed sales import through metric snapshots and report references. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "spring.ai.mcp.server.enabled=false")
@EnabledIfEnvironmentVariable(named = "INSIGHT_IT", matches = "true")
@Transactional
class SalesResultsIT {
    private static final String PACK = "manufacturing";
    private static final String MONTH = "2026-11";
    private static final long TENANT = 914L;
    private static final AsClaims CLAIMS = claims(TENANT);

    @Autowired private PackActivationService activation;
    @Autowired private ExcelImportService imports;
    @Autowired private ExcelPreviewService previews;
    @Autowired private DatasetService datasets;
    @Autowired private PackMetricController metrics;
    @Autowired private MonthlyReportController monthly;
    @Autowired private ReportController reports;
    @Autowired private ObjectMapper json;
    private MockMvc api;

    @BeforeEach
    void setup() {
        api = MockMvcBuilders.standaloneSetup(metrics, reports, monthly)
                .setMessageConverters(new StringHttpMessageConverter(),
                        new MappingJackson2HttpMessageConverter(json)).build();
        activation.activate(TENANT, PACK, null, CLAIMS.userId(), CLAIMS.username());
    }

    @Test
    void importsOneConfirmedSalesMonthCalculatesPaidMetricsAndPinsThemInReport() throws Exception {
        byte[] workbook = workbook();
        var file = new MockMultipartFile("file", "sales.xlsx", "application/octet-stream", workbook);
        var mapping = previews.preview(file).sales().mapping();
        var imported = imports.importSales(workbook, "sales.xlsx", mapping, TENANT,
                CLAIMS.userId(), CLAIMS.username());
        long versionId = imported.version().datasetVersionId();
        datasets.publish(versionId, TENANT);

        JsonNode revenue = execute("SALES_REVENUE", versionId);
        JsonNode orderValue = execute("AOV", versionId);
        JsonNode refundRate = execute("REFUND_RATE", versionId);

        assertThat(revenue.path("value").intValue()).isEqualTo(61407);
        assertThat(orderValue.path("value").intValue()).isEqualTo(6939);
        assertThat(refundRate.path("value").decimalValue()).isEqualByComparingTo("0.034775");
        assertThat(orderValue.path("denominator").intValue()).isEqualTo(10);
        assertThat(refundRate.path("numerator").intValue()).isEqualTo(2500);
        assertThat(refundRate.path("denominator").intValue()).isEqualTo(71890);

        JsonNode series = trend("SALES_REVENUE", revenue.path("id").longValue());
        assertThat(series.path("points").get(0).path("period").asText()).isEqualTo("2026-10");
        assertThat(series.path("points").get(0).path("resultId").isNull()).isTrue();
        assertThat(series.path("points").get(1).path("period").asText()).isEqualTo("2026-11");
        assertThat(series.path("points").get(1).path("resultId").longValue())
                .isEqualTo(revenue.path("id").longValue());
        assertThat(series.path("points").get(1).path("datasetVersionId").longValue())
                .isEqualTo(versionId);

        JsonNode report = createReport(versionId, revenue, orderValue, refundRate);
        JsonNode body = json.readTree(report.path("jsonBody").textValue());
        assertThat(body.path("metrics").toString()).contains(
                "SALES_REVENUE", "AOV", "REFUND_RATE", revenue.path("id").asText());
        String html = html(report.path("id").longValue());
        assertThat(html).contains("SALES_REVENUE", "61407", "AOV", "6939", "REFUND_RATE", "3.48%");
    }

    @Test
    void orderLinesAreDeniedWithoutAnExplicitDetailRoleGrantEvenForAnAnalyst() throws Exception {
        api.perform(get("/api/v1/insight/reports/1/rankings/1/groups/1/orders")
                .requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)).andExpect(status().isForbidden());
    }

    @Test
    void costRowsAreDeniedWithoutAnExplicitDetailRoleGrantEvenForAnAnalyst() throws Exception {
        api.perform(get("/api/v1/insight/pack-metrics/results/1/cost-rows")
                .requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)).andExpect(status().isForbidden());
    }

    @Test
    void expenseAndServiceRowsDenyAnalystsWithoutExplicitGrants() throws Exception {
        for (String component : List.of("platform_fee", "after_sales_fee")) {
            api.perform(get("/api/v1/insight/pack-metrics/results/1/expense-rows").param("component", component)
                    .requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)).andExpect(status().isForbidden());
        }
    }

    @Test
    void existingPackBindingsReceiveTheSameSalesAndCostDefinitionsWithoutReactivation(
            @Autowired PackBindingService bindings, @Autowired DataSource database) throws Exception {
        var existing = claims(915L);
        bindings.bind(existing.tenantId(), PACK, null, existing.userId(), existing.username());
        var migration = new ResourceDatabasePopulator(
                new ClassPathResource("db/migration/V70__repeat_buyers_and_sold_skus.sql"),
                new ClassPathResource("db/migration/V77__direct_cost_and_gross_margin.sql"),
                new ClassPathResource("db/migration/V87__monthly_expense_and_profit.sql"),
                new ClassPathResource("db/migration/V88__inventory_turnover_and_picking_accuracy.sql"));
        migration.execute(database);
        migration.execute(database);
        var installed = definitions(CLAIMS);
        var upgraded = definitions(existing);
        for (String code : List.of("REPURCHASE_RATE", "SKU_AVG_CONTRIBUTION", "DIRECT_COST", "GROSS_MARGIN",
                "VARIABLE_COST", "EXPENSE_RATE", "OPERATING_PROFIT",
                "INVENTORY_TURNOVER_DAYS", "PICKING_ACCURACY")) {
            var expected = installed.findParents("code").stream().filter(item -> code.equals(item.path("code").asText()))
                    .findFirst().orElseThrow();
            assertThat(upgraded.findParents("code")).filteredOn(item -> code.equals(item.path("code").asText()))
                    .singleElement().satisfies(item -> {
                        for (String key : List.of("formula", "unit", "version", "definition", "limitations", "status")) {
                            assertThat(item.path(key)).as(key).isEqualTo(expected.path(key));
                        }
                    });
        }
    }

    private JsonNode definitions(AsClaims actor) throws Exception {
        var response = api.perform(get("/api/v1/insight/pack-metrics/definitions").param("packCode", PACK)
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, actor))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).path("data");
    }

    private long publishSales() throws Exception {
        byte[] workbook = workbook();
        var file = new MockMultipartFile("file", "sales.xlsx", "application/octet-stream", workbook);
        var imported = imports.importSales(workbook, "sales.xlsx", previews.preview(file).sales().mapping(),
                TENANT, CLAIMS.userId(), CLAIMS.username());
        long version = imported.version().datasetVersionId();
        datasets.publish(version, TENANT);
        return version;
    }

    @Test
    void savedReportReusesThePublishedBuyerAndSkuSnapshotsWithoutPersonalDetails() throws Exception {
        long version = publishSales();
        var buyers = execute("REPURCHASE_RATE", version);
        var skus = execute("SKU_AVG_CONTRIBUTION", version);
        var report = createReport(version, buyers, skus);
        var facts = json.readTree(report.path("jsonBody").textValue()).path("metrics");
        assertThat(facts).anySatisfy(item -> {
            assertThat(item.path("code").asText()).isEqualTo("REPURCHASE_RATE");
            assertThat(item.path("resultId")).isEqualTo(buyers.path("id"));
            assertThat(item.path("value").decimalValue()).isEqualByComparingTo("0.25");
        });
        assertThat(facts).anySatisfy(item -> {
            assertThat(item.path("code").asText()).isEqualTo("SKU_AVG_CONTRIBUTION");
            assertThat(item.path("resultId")).isEqualTo(skus.path("id"));
            assertThat(item.path("value").decimalValue()).isEqualByComparingTo("9912.86");
        });
        assertThat(html(report.path("id").longValue())).contains("25.00%", "9912.86", "CNY/SKU")
                .doesNotContain("U10", "O10", "P7");
    }

    @Test
    void anUnconfiguredChapterResourceCannotTurnPaidSalesIntoAnAiReport() throws Exception {
        long version = publishSales();
        var result = execute("AOV", version);
        var response = api.perform(post("/api/v1/insight/reports/generate")
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS).header("Authorization", "Bearer test-writer")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"requestId":"db131f00-0c64-44da-bacf-7fdff7f67804","period":"2026-11","datasetVersionId":%d,
                                 "perspective":"SALES","scope":"ALL","sections":["ORDER_VALUE"],
                                 "packCode":"manufacturing","metricResultIds":[%d]}
                                """.formatted(version, result.path("id").longValue())))
                .andExpect(status().isServiceUnavailable()).andReturn().getResponse();
        assertThat(json.readTree(response.getContentAsByteArray()).path("message").asText()).isEqualTo("AS_NOT_CONFIGURED");
    }

    private JsonNode execute(String code, long versionId) throws Exception {
        var response = api.perform(post("/api/v1/insight/pack-metrics/{code}/execute", code)
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)
                        .param("packCode", PACK).param("period", MONTH)
                        .param("datasetVersionId", String.valueOf(versionId)))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).path("data");
    }

    private JsonNode trend(String code, long resultId) throws Exception {
        var response = api.perform(post("/api/v1/insight/pack-metrics/{code}/series", code)
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"packCode\":\"manufacturing\",\"periods\":[\"2026-10\",\"2026-11\"],\"resultId\":%d}"
                                .formatted(resultId)))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).path("data");
    }

    private JsonNode createReport(long versionId, JsonNode... results) throws Exception {
        var payload = json.createObjectNode().put("period", MONTH).put("datasetVersionId", versionId)
                .put("scope", "ALL").put("packCode", PACK);
        payload.putArray("sections").add("METRICS");
        var ids = payload.putArray("metricResultIds");
        for (var result : results) ids.add(result.path("id").longValue());
        String request = payload.toString();
        var response = api.perform(post("/api/v1/insight/reports")
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS)
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).path("data");
    }

    private String html(long reportId) throws Exception {
        return api.perform(get("/api/v1/insight/reports/{id}/html", reportId)
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, CLAIMS))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    static byte[] workbook() throws Exception {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Sales");
            row(sheet, 1, "订单号", "业务日期", "用户ID", "产品编码", "渠道",
                    "含税GMV（元）", "退款金额（元）", "支付状态");
            Object[][] records = {
                    {"O1", "2026-11-02", "U1", "P1", "店铺", 5000, 0, "已支付"},
                    {"O1", "2026-11-02", "U1", "P2", "店铺", 2000, 0, "已支付"},
                    {"O2", "2026-11-03", "U2", "P1", "店铺", 7000, 500, "已支付"},
                    {"O3", "2026-11-04", "U3", "P3", "平台", 7000, 0, "已支付"},
                    {"O4", "2026-11-05", "U4", "P4", "平台", 7000, 1000, "已支付"},
                    {"O5", "2026-11-06", "U5", "P5", "平台", 7000, 0, "已支付"},
                    {"O6", "2026-11-07", "U6", "P6", "平台", 7000, 0, "已支付"},
                    {"O7", "2026-11-08", "U7", "P7", "平台", 7000, 500, "已支付"},
                    {"O8", "2026-11-09", "U10", "P2", "平台", 7000, 0, "已支付"},
                    {"O9", "2026-11-10", "U2", "P1", "平台", 7000, 0, "已支付"},
                    {"O10", "2026-11-11", "U10", "P3", "平台", 8890, 500, "已支付"}
            };
            for (int index = 0; index < records.length; index++) {
                row(sheet, index + 2, records[index]);
            }
            workbook.write(output);
            return output.toByteArray();
        }
    }

    static void row(org.apache.poi.ss.usermodel.Sheet sheet, int number, Object... values) {
        var row = sheet.createRow(number - 1);
        for (int index = 0; index < values.length; index++) {
            Object value = values[index];
            if (value instanceof Number numberValue) {
                row.createCell(index).setCellValue(numberValue.doubleValue());
            } else {
                row.createCell(index).setCellValue(String.valueOf(value));
            }
        }
    }

    private static AsClaims claims(long tenantId) {
        return new AsClaims(true, 1L, "reviewer", tenantId, "tenant", "ACTIVE",
                List.of("ANALYST"), Instant.now().plusSeconds(600));
    }
}
