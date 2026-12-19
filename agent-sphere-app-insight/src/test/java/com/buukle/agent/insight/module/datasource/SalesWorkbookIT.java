package com.buukle.agent.insight.module.datasource;

import com.buukle.agent.insight.module.dataset.controller.DatasetController;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.dataset.service.FieldMappingService;
import com.buukle.agent.insight.module.datasource.controller.DatasetImportController;
import com.buukle.agent.insight.module.datasource.service.BatchImportService;
import com.buukle.agent.insight.module.metric.controller.PackMetricController;
import com.buukle.agent.insight.module.metric.dto.PackMetricResultVO;
import com.buukle.agent.insight.pack.PackActivationService;
import com.buukle.agent.insight.security.dto.AsClaims;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static com.buukle.agent.insight.module.datasource.SalesWorkbookTest.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Requires an isolated Postgres database with the regular import job executor enabled. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"spring.ai.mcp.server.enabled=false", "insight.job.poll-interval-ms=100"})
@EnabledIfEnvironmentVariable(named = "INSIGHT_IT", matches = "true")
class SalesWorkbookIT {
    private static final String DATASETS = "/api/v1/insight/datasets";
    private static final String IMPORT = DATASETS + "/import";
    private static final String METRICS = "/api/v1/insight/pack-metrics";
    private static final String PACK = "manufacturing";
    private static final String MONTH = "2026-11";
    private static final String REFUND_MONTH = "2026-12";
    private static final Object[] SALES_COLUMNS = {"订单号", "订单日期", "用户ID", "产品编码", "含税GMV", "退款金额", "支付状态"};
    private final long tenant = ThreadLocalRandom.current().nextLong(1_000_000, Long.MAX_VALUE);
    @Autowired private DatasetImportController controller;
    @Autowired private DatasetController publication;
    @Autowired private PackMetricController metrics;
    @Autowired private PackActivationService activation;
    @Autowired private BatchImportService batches;
    @Autowired private DatasetService datasets;
    @Autowired private FieldMappingService mappings;
    @Autowired private ObjectMapper json;
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.standaloneSetup(controller, publication, metrics).build();
    }

    @Test
    void repeatBuyersNeedDifferentPaidOrdersEvenWhenOneOrderHasMultipleProducts() throws Exception {
        long version = 0;
        for (boolean split : new boolean[]{false, true}) {
            var imported = confirmSales(novemberSales(split));
            version = split ? replaceSales(version, imported) : publishSales(imported);
            var rate = executeAndRead("REPURCHASE_RATE", version);
            assertThat(rate.status()).isEqualTo("COMPUTED");
            assertThat(rate.unit()).isEqualTo("RATIO");
            assertThat(rate.numerator()).isEqualByComparingTo("2");
            assertThat(rate.denominator()).isEqualByComparingTo("8");
            assertThat(rate.value()).isEqualByComparingTo("0.25");
            assertThat(rate.basis().rowCount()).isEqualTo(split ? 11 : 10);
            assertThat(rate.basis().inputs().get("countDistinctPaid(order_no)")).isEqualByComparingTo("10");
        }
    }

    @Test
    void averageContributionUsesNetTaxInclusiveSalesPerSoldSkuAndIgnoresListings() throws Exception {
        long version = 0;
        for (boolean split : new boolean[]{false, true}) {
            var imported = confirmSales(novemberSales(split));
            version = split ? replaceSales(version, imported) : publishSales(imported);
            var average = executeAndRead("SKU_AVG_CONTRIBUTION", version);
            assertThat(average.status()).isEqualTo("COMPUTED");
            assertThat(average.unit()).isEqualTo("CNY/SKU");
            assertThat(average.numerator()).isEqualByComparingTo("69390");
            assertThat(average.denominator()).isEqualByComparingTo("7");
            assertThat(average.value()).isEqualByComparingTo("9912.86");
            assertThat(average.basis().inputs().get("gross_gmv")).isEqualByComparingTo("71890");
            assertThat(average.basis().inputs().get("refund_amount")).isEqualByComparingTo("2500");
            assertThat(average.basis().inputs().get("countDistinctPaid(product_code)")).isEqualByComparingTo("7");
        }
    }

    @Test
    void bothSnapshotsExplainPaidLineConsolidationAndKeepTheSelectedSourceWithoutCustomerDetails() throws Exception {
        long version = publishSales(confirmSales(novemberSales(true)));
        for (String code : List.of("REPURCHASE_RATE", "SKU_AVG_CONTRIBUTION")) {
            var result = executeAndRead(code, version);
            var inputs = result.basis().inputs();
            assertThat(inputs.get("paidRows")).isEqualByComparingTo("11");
            assertThat(inputs.get("countDistinctPaid(order_no)")).isEqualByComparingTo("10");
            assertThat(inputs.get("countDistinctPaid(user_id)")).isEqualByComparingTo("8");
            assertThat(inputs.get("countRepeatBuyers()")).isEqualByComparingTo("2");
            assertThat(inputs.get("countDistinctPaid(product_code)")).isEqualByComparingTo("7");
            JsonNode basis = json.valueToTree(result.basis());
            assertThat(basis.at("/source/fileName").asText()).isEqualTo("sales.xlsx");
            assertThat(basis.at("/source/sheetName").asText()).isEqualTo("Sales");
            assertThat(basis.toString()).doesNotContain("U1", "O1", "P1");
            mvc.perform(get(METRICS + "/results/{id}", result.id())
                            .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(tenant + 1)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void missingPaidInputsAreNotZeroAndDoNotInvalidateIndependentMeasures() throws Exception {
        for (String field : List.of("order_no", "user_id", "product_code", "refund_amount", "gross_gmv")) {
            var imported = confirmSales(workbook(SALES_COLUMNS,
                    new Object[]{"O1", "2026-11-06", "U1", "P1", 113, 113, "全额退款"}));
            long version = imported.at("/results/0/datasetVersionId").longValue();
            mappings.replace(version, tenant, mappings.list(version, tenant).stream()
                    .filter(mapping -> !mapping.semanticField().equals(field)).toList());
            publishVersion(version);
            var rate = executeAndRead("REPURCHASE_RATE", version);
            var average = executeAndRead("SKU_AVG_CONTRIBUTION", version);
            boolean buyerField = field.equals("order_no") || field.equals("user_id");
            var missing = buyerField ? rate : average;
            var zero = buyerField ? average : rate;
            assertThat(missing.status()).as(field).isEqualTo("MISSING_INPUT");
            assertThat(missing.reason()).contains(field);
            assertThat(missing.value()).isNull();
            assertThat(zero.status()).isEqualTo("COMPUTED");
            assertThat(zero.denominator()).isEqualByComparingTo("1");
            assertThat(zero.value()).isZero();
        }
    }

    @Test
    void missingCellsInMappedPaidRowsMustNotSilentlyLowerAmountsOrDistinctCounts() throws Exception {
        var file = workbook(SALES_COLUMNS,
                new Object[]{"O1", "2026-11-09", "U1", "P1", 113, 0, "已支付"},
                new Object[]{"O2", "2026-11-10", "", "P2", 500, "", "已支付"});
        long version = publishGeneral(file);
        var rate = executeAndRead("REPURCHASE_RATE", version);
        assertThat(rate.status()).isEqualTo("MISSING_INPUT");
        assertThat(rate.reason()).contains("user_id");
        assertThat(rate.value()).isNull();
        var average = executeAndRead("SKU_AVG_CONTRIBUTION", version);
        assertThat(average.status()).isEqualTo("MISSING_INPUT");
        assertThat(average.reason()).isEqualTo("refund_amount");
        assertThat(average.denominator()).isEqualByComparingTo("2");
        assertThat(average.value()).isNull();
    }

    @Test
    void unusableSalesAmountsDoNotPreventCountingRepeatBuyers() throws Exception {
        long version = publishGeneral(workbook(SALES_COLUMNS,
                new Object[]{"O1", "2026-11-09", "U1", "P1", 113, 0, "已支付"},
                new Object[]{"O2", "2026-11-10", "U1", "P2", "unknown", 0, "已支付"}));
        assertThat(executeAndRead("REPURCHASE_RATE", version).value()).isEqualByComparingTo("1");
        var average = executeAndRead("SKU_AVG_CONTRIBUTION", version);
        assertThat(average.status()).isEqualTo("MISSING_INPUT");
        assertThat(average.reason()).isEqualTo("gross_gmv");
        assertThat(average.value()).isNull();
    }

    @Test
    void blankAndZeroAreDifferentForPayingUsersAndSoldSkus() throws Exception {
        long version = publishGeneral(workbook(SALES_COLUMNS,
                new Object[]{"O0", "2026-11-15", "U0", "P0", 900, 0, "未支付"}));
        for (String code : List.of("REPURCHASE_RATE", "SKU_AVG_CONTRIBUTION")) {
            var unavailable = executeAndRead(code, version);
            assertThat(unavailable.status()).isEqualTo("NOT_CALCULABLE");
            assertThat(unavailable.reason()).isEqualTo("ZERO_DENOMINATOR");
            assertThat(unavailable.value()).isNull();
            assertThat(unavailable.numerator()).isZero();
            assertThat(unavailable.denominator()).isZero();
        }
    }

    @Test
    void aFullRefundCountsAsAnotherPaymentAndThirdOrdersDoNotCountTheBuyerTwice() throws Exception {
        long version = publishGeneral(workbook(SALES_COLUMNS,
                new Object[]{"O1", "2026-11-07", "U1", "P1", 130, 10, "已支付"},
                new Object[]{"O2", "2026-11-08", "U1", "P2", 100, 100, "全额退款"},
                new Object[]{"O3", "2026-11-09", "U2", "P1", 70, 0, "已支付"},
                new Object[]{"O4", "2026-11-09", "U2", "P1", 50, 0, "已支付"},
                new Object[]{"O5", "2026-11-09", "U2", "P1", 60, 0, "已支付"},
                new Object[]{"O6", "2026-11-10", "U3", "P1", 100, 0, "已支付"},
                new Object[]{"O7", "2026-11-11", "U3", "P3", 700, 0, "未支付"}));
        var rate = executeAndRead("REPURCHASE_RATE", version);
        assertThat(rate.numerator()).isEqualByComparingTo("2");
        assertThat(rate.denominator()).isEqualByComparingTo("3");
        assertThat(rate.value()).isEqualByComparingTo("0.666667");
        var average = executeAndRead("SKU_AVG_CONTRIBUTION", version);
        assertThat(average.numerator()).isEqualByComparingTo("400");
        assertThat(average.denominator()).isEqualByComparingTo("2");
        assertThat(average.value()).isEqualByComparingTo("200");
    }

    @Test
    void correctedSalesWithoutAStatusColumnAreIndependentAndUseOnlyTheConfirmedRelease() throws Exception {
        long original = publishSales(confirmSales(novemberSales(false)));
        long correction = replaceSales(original, confirmSales(workbook(
                new Object[]{"订单号", "订单日期", "用户ID", "产品编码", "含税GMV", "退款金额"},
                new Object[]{"O1", "2026-11-02", "U1", "P1", 11, 0},
                new Object[]{"O1", "2026-11-02", "U1", "P2", 15, 1})));
        assertThat(executeAndRead("REPURCHASE_RATE", correction).value()).isZero();
        assertThat(executeAndRead("SKU_AVG_CONTRIBUTION", correction).value()).isEqualByComparingTo("12.50");
        assertThat(executeAndRead("REPURCHASE_RATE", original).value()).isEqualByComparingTo("0.25");
        assertThat(executeAndRead("SKU_AVG_CONTRIBUTION", original).value()).isEqualByComparingTo("9912.86");
        for (String code : List.of("REPURCHASE_RATE", "SKU_AVG_CONTRIBUTION")) {
            var selected = mvc.perform(post(METRICS + "/{code}/execute-auto", code)
                            .param("packCode", PACK).param("period", MONTH)
                            .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(tenant)))
                    .andExpect(status().isOk()).andReturn().getResponse();
            assertThat(json.readTree(selected.getContentAsByteArray()).at("/data/datasetVersionId").longValue())
                    .isEqualTo(correction);
            mvc.perform(post(METRICS + "/{code}/execute-auto", code).param("packCode", PACK)
                            .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(tenant)))
                    .andExpect(status().isBadRequest());
            mvc.perform(post(METRICS + "/{code}/execute", code).param("packCode", PACK).param("period", REFUND_MONTH)
                            .param("datasetVersionId", Long.toString(original))
                            .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(tenant)))
                    .andExpect(status().isBadRequest());
        }
    }

    static MockMultipartFile novemberSales(boolean split) throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sales = book.createSheet("Sales");
            row(sales, 1, SALES_COLUMNS);
            row(sales, 2, "O1", "2026-11-02", "U1", "P1", 7000, 0, "已支付");
            row(sales, 3, "O2", "2026-11-03", "U2", "P2", 7000, 500, "部分退款");
            row(sales, 4, "O3", "2026-11-04", "U3", "P3", split ? 5000 : 7000, 0, "已支付");
            row(sales, 5, "O4", "2026-11-05", "U4", "P4", 7000, 1000, "已支付");
            row(sales, 6, "O5", "2026-11-06", "U5", "P5", 7000, 0, "已支付");
            row(sales, 7, "O6", "2026-11-07", "U6", "P6", 7000, 0, "已支付");
            row(sales, 8, "O7", "2026-11-08", "U7", "P7", 7000, 500, "已支付");
            row(sales, 9, "O8", "2026-11-09", "U8", "P2", 7000, 0, "已支付");
            row(sales, 10, "O9", "2026-11-10", "U1", "P1", 7000, 0, "已支付");
            row(sales, 11, "O10", "2026-11-11", "U2", "P3", 8890, 500, "已支付");
            if (split) {
                row(sales, 12, "O3", "2026-11-04", "U3", "P4", 2000, 0, "已支付");
                row(sales, 13, "O11", "2026-11-22", "U4", "P8", 900, 0, "未支付");
                var catalog = book.createSheet("Catalog");
                row(catalog, 1, "产品编码", "上架状态", "销量");
                row(catalog, 2, "P8", "已上架", 0);
            }
            return SalesWorkbookTest.file(book);
        }
    }

    @Test
    void decemberRefundReducesTheConfirmedNovemberOrderMonthOnly() throws Exception {
        var file = workbook(new Object[]{"订单号", "退款日期", "订单日期", "用户ID", "产品编码", "含税GMV", "退款金额", "支付状态"},
                new Object[]{"O1", "2026-12-02", "2026-11-30", "U1", "P1", 339, 113, "部分退款"});
        var review = preview(file, tenant, null);
        assertThat(review.path("summary").isNull()).isTrue();
        assertThat(review.path("issues")).anySatisfy(issue ->
                assertThat(issue.path("field").asText()).isEqualTo("business_date"));
        var mapping = review.path("mapping");
        ((ObjectNode) mapping.path("columns")).put("business_date", 3);
        var confirmed = preview(file, tenant, mapping);
        assertThat(confirmed.path("issues")).isEmpty();
        assertThat(confirmed.at("/businessDate/column").asInt()).isEqualTo(3);
        assertThat(confirmed.at("/businessDate/source").asText()).isEqualTo("ROW_DATE");
        assertThat(confirmed.at("/summary/period").asText()).isEqualTo(MONTH);
        var imported = confirm(file, confirmed.path("mapping"));
        assertThat(imported.path("salesSummary")).isEqualTo(confirmed.path("summary"));
        long version = publishSales(imported);
        assertThat(datasets.periods(tenant).periods()).containsExactly(MONTH);

        var revenue = executeAndRead("SALES_REVENUE", version);
        assertThat(revenue.value()).isEqualByComparingTo("200");
        assertThat(revenue.basis().inputs().get("gross_gmv")).isEqualByComparingTo("339");
        assertThat(revenue.basis().inputs().get("refund_amount")).isEqualByComparingTo("113");
        var orderValue = executeAndRead("AOV", version);
        assertThat(orderValue.value()).isEqualByComparingTo("226");
        var rate = executeAndRead("REFUND_RATE", version);
        assertThat(rate.numerator()).isEqualByComparingTo("113");
        assertThat(rate.denominator()).isEqualByComparingTo("339");
        assertThat(rate.value()).isEqualByComparingTo("0.333333");
        mvc.perform(post(METRICS + "/REFUND_RATE/execute")
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(tenant))
                        .param("packCode", PACK).param("period", REFUND_MONTH)
                        .param("datasetVersionId", Long.toString(version)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void fullyRefundedOrderStillCountsAsOnePaymentWithZeroNetValue() throws Exception {
        var file = workbook(SALES_COLUMNS, new Object[]{"O1", "2026-11-15", "U1", "P1", 113, 113, "全额退款"},
                new Object[]{"O2", "2026-11-16", "U2", "P2", 900, 0, "未支付"});
        var imported = confirmSales(file);
        assertThat(imported.at("/salesSummary/sourceRows").toString()).isEqualTo("[2]");
        long version = publishSales(imported);

        var orderValue = executeAndRead("AOV", version);
        assertThat(orderValue.status()).isEqualTo("COMPUTED");
        assertThat(orderValue.value()).isZero();
        assertThat(orderValue.numerator()).isZero();
        assertThat(orderValue.denominator()).isEqualByComparingTo("1");
        assertThat(orderValue.basis().inputs().get("countDistinctPaid(order_no)")).isEqualByComparingTo("1");
        var revenue = executeAndRead("SALES_REVENUE", version);
        assertThat(revenue.status()).isEqualTo("COMPUTED");
        assertThat(revenue.value()).isZero();
        var rate = executeAndRead("REFUND_RATE", version);
        assertThat(rate.numerator()).isEqualByComparingTo("113");
        assertThat(rate.denominator()).isEqualByComparingTo("113");
        assertThat(rate.value()).isEqualByComparingTo("1");
    }

    @Test
    void twoProductsCountAsOnePaidOrderAndNoRefundIsAComputedZeroRate() throws Exception {
        var file = workbook(SALES_COLUMNS, new Object[]{"O1", "2026-11-03", "U1", "P1", 90, 0, "已支付"},
                new Object[]{"O1", "2026-11-03", "U1", "P2", 136, 0, "已支付"});
        long version = publishSales(confirmSales(file));

        var orderValue = executeAndRead("AOV", version);
        assertThat(orderValue.basis().rowCount()).isEqualTo(2);
        assertThat(orderValue.basis().inputs().get("countDistinctPaid(order_no)")).isEqualByComparingTo("1");
        assertThat(orderValue.numerator()).isEqualByComparingTo("226");
        assertThat(orderValue.denominator()).isEqualByComparingTo("1");
        assertThat(orderValue.value()).isEqualByComparingTo("226");
        var rate = executeAndRead("REFUND_RATE", version);
        assertThat(rate.status()).isEqualTo("COMPUTED");
        assertThat(rate.reason()).isNull();
        assertThat(rate.value()).isZero();
        assertThat(rate.numerator()).isZero();
        assertThat(rate.denominator()).isEqualByComparingTo("226");
        assertThat(rate.basis().inputs().get("refund_amount")).isZero();
        assertThat(rate.basis().inputs().get("gross_gmv")).isEqualByComparingTo("226");
    }

    @Test
    void zeroGmvMakesTheRefundRateNotCalculableButOrderValueIsStillZero() throws Exception {
        var file = workbook(SALES_COLUMNS, new Object[]{"O1", "2026-11-04", "U1", "P1", 0, 0, "已支付"});
        long version = publishSales(confirmSales(file));

        var rate = executeAndRead("REFUND_RATE", version);
        assertThat(rate.status()).isEqualTo("NOT_CALCULABLE");
        assertThat(rate.reason()).isEqualTo("ZERO_DENOMINATOR");
        assertThat(rate.value()).isNull();
        assertThat(rate.numerator()).isZero();
        assertThat(rate.denominator()).isZero();
        assertThat(rate.basis().inputs().get("gross_gmv")).isZero();
        assertThat(rate.basis().inputs().get("refund_amount")).isZero();
        var orderValue = executeAndRead("AOV", version);
        assertThat(orderValue.status()).isEqualTo("COMPUTED");
        assertThat(orderValue.value()).isZero();
        assertThat(orderValue.denominator()).isEqualByComparingTo("1");
    }

    @Test
    void noPaidOrdersInAMappedWorkbookMakesOrderValueNotCalculable() throws Exception {
        // The general workbook entry retains unpaid lines, unlike the paid-only sales import.
        var file = workbook(SALES_COLUMNS, new Object[]{"O1", "2026-11-06", "U1", "P1", 113, 0, "未支付"});
        long version = publishGeneral(file);
        var orderValue = executeAndRead("AOV", version);
        assertThat(orderValue.status()).isEqualTo("NOT_CALCULABLE");
        assertThat(orderValue.reason()).isEqualTo("ZERO_DENOMINATOR");
        assertThat(orderValue.value()).isNull();
        assertThat(orderValue.numerator()).isZero();
        assertThat(orderValue.denominator()).isZero();
        assertThat(orderValue.basis().rowCount()).isOne();
        assertThat(orderValue.basis().inputs().get("countDistinctPaid(order_no)")).isZero();
        assertThat(orderValue.basis().inputs().get("gross_gmv")).isZero();
    }

    @Test
    void missingRefundColumnCannotBeConfirmedAsZero() throws Exception {
        var file = workbook(new Object[]{"订单号", "订单日期", "用户ID", "产品编码", "含税GMV"},
                new Object[]{"O1", "2026-11-05", "U1", "P1", 113});
        var review = preview(file, tenant, null);
        assertThat(review.path("summary").isNull()).isTrue();
        assertThat(review.at("/issues/0/code").asText()).isEqualTo("MISSING");
        assertThat(review.at("/issues/0/field").asText()).isEqualTo("refund_amount");
        var rejected = submit(file, review.path("mapping"), "FAILED");
        assertThat(rejected.at("/results/0/message").asText()).contains("MISSING", "refund_amount");
        assertThat(datasets.versions(tenant, null)).isEmpty();
    }

    @Test
    void publishedVersionWithoutRefundMappingNeedsInputForAllThreeMetrics() throws Exception {
        var file = workbook(SALES_COLUMNS, new Object[]{"O1", "2026-11-05", "U1", "P1", 113, 12, "已支付"});
        var imported = confirmSales(file);
        long version = imported.at("/results/0/datasetVersionId").longValue();
        // A separate valid import can have an incomplete semantic mapping before publication.
        mappings.replace(version, tenant, mappings.list(version, tenant).stream()
                .filter(field -> !field.semanticField().equals("refund_amount")).toList());
        publishVersion(version);

        var revenue = executeAndRead("SALES_REVENUE", version);
        var orderValue = executeAndRead("AOV", version);
        var rate = executeAndRead("REFUND_RATE", version);
        for (var result : List.of(revenue, orderValue, rate)) {
            assertThat(result.status()).as(result.metricCode()).isEqualTo("MISSING_INPUT");
            assertThat(result.reason()).isEqualTo("refund_amount");
            assertThat(result.value()).isNull();
            assertThat(result.basis().inputs()).containsEntry("refund_amount", null);
            assertThat(result.basis().inputs().get("gross_gmv")).isEqualByComparingTo("113");
            assertThat(result.numerator()).isNull();
        }
        assertThat(orderValue.denominator()).isEqualByComparingTo("1");
        assertThat(rate.denominator()).isEqualByComparingTo("113");
    }

    private static MockMultipartFile workbook(Object[]... rows) throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("销售订单明细");
            for (int i = 0; i < rows.length; i++) row(sheet, i + 1, rows[i]);
            return SalesWorkbookTest.file(book);
        }
    }

    private JsonNode confirmSales(MockMultipartFile file) throws Exception {
        var review = preview(file, tenant, null);
        assertThat(review.path("issues")).isEmpty();
        return confirm(file, review.path("mapping"));
    }

    private long publishGeneral(MockMultipartFile file) throws Exception {
        var response = mvc.perform(multipart(IMPORT).file(file).param("packCode", PACK)
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(tenant)))
                .andExpect(status().isOk()).andReturn().getResponse();
        long version = json.readTree(response.getContentAsByteArray()).at("/data/datasetVersionId").longValue();
        return publishVersion(version);
    }

    private long replaceSales(long base, JsonNode imported) throws Exception {
        long sales = imported.at("/results/0/datasetVersionId").longValue();
        var response = mvc.perform(post(DATASETS + "/monthly-releases")
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(tenant))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {"period":"2026-11","baseVersionId":%d,"ids":[%d],"carryIds":[]}
                                """.formatted(base, sales)))
                .andExpect(status().isOk()).andReturn().getResponse();
        var next = json.readTree(response.getContentAsByteArray()).path("data");
        assertThat(next.at("/sources/0/id").asLong()).isEqualTo(sales);
        assertThat(next.path("datasetVersionId").asLong()).isNotIn(base, sales);
        return next.path("datasetVersionId").longValue();
    }

    private long publishSales(JsonNode imported) throws Exception {
        return publishVersion(imported.at("/results/0/datasetVersionId").longValue());
    }

    private long publishVersion(long version) throws Exception {
        var actor = claims(tenant);
        activation.activate(tenant, PACK, null, actor.userId(), actor.username());
        assertThat(datasets.version(version, tenant).status()).isEqualTo("RELEASED");
        var published = mvc.perform(post(DATASETS + "/versions/{id}/publish", version)
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, actor))
                .andExpect(status().isOk()).andReturn().getResponse();
        var result = json.readTree(published.getContentAsByteArray()).path("data");
        assertThat(result.path("id").longValue()).isEqualTo(version);
        assertThat(result.path("status").asText()).isEqualTo("PUBLISHED");
        return version;
    }

    private PackMetricResultVO executeAndRead(String code, long version) throws Exception {
        var response = mvc.perform(post(METRICS + "/{code}/execute", code)
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(tenant)).param("packCode", PACK)
                        .param("period", MONTH).param("datasetVersionId", Long.toString(version)))
                .andExpect(status().isOk()).andReturn().getResponse();
        long id = json.readTree(response.getContentAsByteArray()).at("/data/id").longValue();
        var detail = mvc.perform(get(METRICS + "/results/{id}", id)
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(tenant)))
                .andExpect(status().isOk()).andReturn().getResponse();
        var result = json.treeToValue(json.readTree(detail.getContentAsByteArray()).path("data"),
                PackMetricResultVO.class);
        assertThat(result.id()).isEqualTo(id);
        assertThat(result.metricCode()).isEqualTo(code);
        assertThat(result.datasetVersionId()).isEqualTo(version);
        assertThat(result.period()).isEqualTo(MONTH);
        assertThat(result.asOf()).isEqualTo(LocalDate.of(2026, 11, 1));
        return result;
    }

    @Test
    void onlyConfirmedSheetsReachTheMartWithTheirOriginalRowNumbersAndAmounts() throws Exception {
        assertThat(datasets.versions(tenant, null)).isEmpty();
        for (boolean rearranged : new boolean[]{false, true}) {
            var file = SalesWorkbookTest.workbook(rearranged);
            var versions = datasets.versions(tenant, null);
            var before = datasets.periods(tenant);
            var review = preview(file, tenant, null);
            assertThat(datasets.versions(tenant, null)).isEqualTo(versions);
            assertThat(datasets.periods(tenant)).isEqualTo(before);
            var imported = confirm(file, review.path("mapping"));
            assertThat(imported.path("results").size()).isOne();
            assertThat(imported.at("/results/0/sheetName").asText()).isEqualTo(rearranged ? "Records" : "Data");
            assertThat(imported.at("/results/0/rowCount").asInt()).isEqualTo(2);
            assertThat(imported.path("salesSummary")).isEqualTo(review.path("summary"));
            assertThat(imported.at("/salesSummary/grossGmv").decimalValue()).isEqualByComparingTo("113.25");
            assertThat(imported.at("/salesSummary/refundAmount").decimalValue()).isEqualByComparingTo("13.25");
            assertThat(imported.at("/salesSummary/sourceRows").toString()).isEqualTo(rearranged ? "[5,8]" : "[2,3]");
            long versionId = imported.at("/results/0/datasetVersionId").asLong();
            var version = datasets.version(versionId, tenant);
            assertThat(version.status()).isEqualTo("RELEASED");
            assertThat(version.asOf()).isEqualTo(LocalDate.of(2026, 11, 1));
            assertThat(mappings.list(versionId, tenant)).extracting("semanticField")
                    .contains("order_no", "business_date", "user_id", "product_code", "sales_channel", "gross_gmv", "refund_amount");
            assertThat(datasets.periods(tenant)).isEqualTo(before);
            if (before.items().isEmpty()) {
                datasets.publish(versionId, tenant);
            } else {
                var previous = before.items().getFirst().datasetVersionId();
                mvc.perform(post(DATASETS + "/monthly-releases")
                                .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(tenant))
                                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                                .content("""
                                        {"period":"2026-11","baseVersionId":%d,"ids":[%d],"carryIds":[]}
                                        """.formatted(previous, versionId)))
                        .andExpect(status().isOk());
                assertThat(datasets.periods(tenant).items().getFirst().datasetVersionId()).isNotEqualTo(previous);
            }
        }
        var published = datasets.periods(tenant);
        preview(SalesWorkbookTest.workbook(true), tenant, null);
        assertThat(datasets.periods(tenant)).isEqualTo(published);
    }

    @Test
    void importsInterleavedSalesAsIndependentMonthlyReleasedCandidates() throws Exception {
        var file = SalesWorkbookTest.multiMonth(false);
        var review = preview(file, tenant, null);
        assertThat(review.path("issues")).isEmpty();
        assertThat(review.path("monthlySummaries").size()).isEqualTo(2);
        assertThat(review.at("/monthlySummaries/0/period").asText()).isEqualTo("2026-10");
        assertThat(review.at("/monthlySummaries/0/rowCount").asInt()).isEqualTo(2);
        assertThat(review.at("/monthlySummaries/0/grossGmv").decimalValue())
                .isEqualByComparingTo("400");
        assertThat(review.at("/monthlySummaries/0/sourceRows").toString()).isEqualTo("[2,4]");
        assertThat(review.at("/monthlySummaries/1/period").asText()).isEqualTo("2026-11");

        var imported = confirm(file, review.path("mapping"));
        assertThat(imported.path("results")).hasSize(2);
        assertThat(imported.path("monthlySummaries")).hasSize(2);
        var october = imported.path("results").findValue("sheetName").asText().contains("2026-10")
                ? imported.path("results").get(0) : imported.path("results").get(1);
        var november = october == imported.path("results").get(0)
                ? imported.path("results").get(1) : imported.path("results").get(0);
        long octoberId = october.path("datasetVersionId").asLong();
        long novemberId = november.path("datasetVersionId").asLong();
        assertThat(datasets.version(octoberId, tenant).status()).isEqualTo("RELEASED");
        assertThat(datasets.version(octoberId, tenant).businessMonth()).isEqualTo("2026-10");
        assertThat(datasets.version(novemberId, tenant).status()).isEqualTo("RELEASED");
        assertThat(datasets.periods(tenant).periods()).isEmpty();

        datasets.publish(octoberId, tenant);
        assertThat(datasets.periods(tenant).periods()).containsExactly("2026-10");
        datasets.publish(novemberId, tenant);
        assertThat(datasets.periods(tenant).periods()).containsExactly("2026-11", "2026-10");
    }

    @Test
    void invalidRowBlocksEveryMonthlyCandidateInTheWorkbook() throws Exception {
        var before = datasets.versions(tenant, null);
        var file = SalesWorkbookTest.multiMonth(true);
        var review = preview(file, tenant, null);
        assertThat(review.path("issues").toString()).contains("INVALID_DATE", "row");
        var imported = submit(file, review.path("mapping"), "FAILED");
        assertThat(imported.path("results")).hasSize(1);
        assertThat(imported.at("/results/0/status").asText()).isEqualTo("FAILED");
        assertThat(datasets.versions(tenant, null)).hasSize(before.size());
    }

    @Test
    void aStaleOrManipulatedRuleCannotPublishOrBecomeAReusableLayout() throws Exception {
        var upload = SalesWorkbookTest.workbook(false);
        var rule = preview(upload, tenant, null).path("mapping");
        ((com.fasterxml.jackson.databind.node.ObjectNode) rule.path("columns")).put("gross_gmv", 8);
        var failed = submit(upload, rule, "FAILED");
        assertThat(failed.at("/results/0/message").asText()).contains("AMBIGUOUS_AMOUNT");
        assertThat(datasets.versions(tenant, null)).isEmpty();
        assertThat(preview(upload, tenant, null).path("reused").asBoolean()).isFalse();
    }

    @Test
    void reusesOnlyConfirmedTenantLayoutAndRereadsCurrentDatesAndAmounts() throws Exception {
        var file = SalesWorkbookTest.custom("2026-11-02", "0.23", "收入列", "退款金额");
        var selection = json.createObjectNode().put("sheet", "Other").put("headerRow", 7);
        var first = preview(file, tenant, selection);
        var rule = first.path("mapping");
        ((com.fasterxml.jackson.databind.node.ObjectNode) rule.path("columns")).put("gross_gmv", 7);
        ((com.fasterxml.jackson.databind.node.ObjectNode) rule.path("units")).put("gross_gmv", "WAN_CNY");
        var corrected = preview(file, tenant, rule);
        assertThat(corrected.at("/summary/grossGmv").decimalValue()).isEqualByComparingTo("2300");
        assertThat(preview(file, tenant, null).path("reused").asBoolean()).isFalse();
        confirm(file, corrected.path("mapping"));

        var next = SalesWorkbookTest.custom("2026-12-12", "0.56", "收入列", "退款金额");
        var prefilled = preview(next, tenant, null);
        assertThat(prefilled.path("reused").asBoolean()).isTrue();
        assertThat(prefilled.at("/mapping/sheet").asText()).isEqualTo("Other");
        assertThat(prefilled.at("/summary/grossGmv").decimalValue()).isEqualByComparingTo("5600");
        assertThat(prefilled.at("/summary/period").asText()).isEqualTo("2026-12");
        assertThat(preview(next, tenant + 1, null).path("reused").asBoolean()).isFalse();
        for (String column : new String[]{"", "含税成交额"}) {
            var changed = SalesWorkbookTest.custom("2026-12-12", "0.56", column, "退款金额（元/分）");
            var needsReview = preview(changed, tenant, selection);
            assertThat(needsReview.path("reused").asBoolean()).isFalse();
            assertThat(needsReview.path("issues").toString()).contains("AMBIGUOUS_UNIT");
            assertThat(needsReview.path("summary").isNull()).isTrue();
        }
    }

    private JsonNode preview(MockMultipartFile file, long tenantId, JsonNode mapping) throws Exception {
        var request = multipart(IMPORT + "/preview").file(file).requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(tenantId));
        if (mapping != null) request.param("salesMapping", mapping.toString());
        var response = mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).at("/data/sales");
    }

    private JsonNode confirm(MockMultipartFile file, JsonNode mapping) throws Exception {
        return submit(file, mapping, "SUCCEEDED");
    }

    private JsonNode submit(MockMultipartFile file, JsonNode mapping, String status) throws Exception {
        var request = multipart(IMPORT + "/batch")
                .file(new MockMultipartFile("files", file.getOriginalFilename(), file.getContentType(), file.getBytes()))
                .param("period", REFUND_MONTH).param("salesMappings", json.writeValueAsString(List.of(mapping)))
                .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(tenant));
        var response = mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse();
        long id = json.readTree(response.getContentAsByteArray()).at("/data/id").asLong();
        await().atMost(Duration.ofSeconds(10)).until(() -> batches.get(id, tenant).finishedAt() != null);
        var batch = batches.get(id, tenant);
        assertThat(batch.status()).as(batch.files().toString()).isEqualTo(status);
        var fetched = mvc.perform(get(IMPORT + "/batches/{id}", id).requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(tenant)))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(fetched.getContentAsByteArray()).at("/data/files/0");
    }

    private static AsClaims claims(long tenantId) {
        return new AsClaims(true, 1L, "tester", tenantId, "test", "ACTIVE", List.of(), Instant.now().plusSeconds(60));
    }
}
