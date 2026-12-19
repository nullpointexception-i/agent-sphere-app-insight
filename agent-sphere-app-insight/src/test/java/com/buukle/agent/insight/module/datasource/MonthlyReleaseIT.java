package com.buukle.agent.insight.module.datasource;

import com.buukle.agent.insight.module.dataset.controller.DatasetController;
import com.buukle.agent.insight.module.dataset.controller.FieldMappingController;
import com.buukle.agent.insight.module.datasource.controller.DatasetImportController;
import com.buukle.agent.insight.module.metric.controller.MetricDefinitionController;
import com.buukle.agent.insight.module.metric.controller.MetricFavoriteController;
import com.buukle.agent.insight.module.metric.controller.PackMetricController;
import com.buukle.agent.insight.module.report.controller.ReportController;
import com.buukle.agent.insight.module.report.controller.ReportOutlineController;
import com.buukle.agent.insight.pack.PackActivationService;
import com.buukle.agent.insight.security.AsAuthFilter;
import com.buukle.agent.insight.security.dto.AsClaims;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real queue, workbook revalidation and Postgres with only the AS identity boundary substituted. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"spring.ai.mcp.server.enabled=false", "insight.job.poll-interval-ms=100",
                "insight.security.cost-detail-roles=ANALYST", "insight.security.expense-detail-roles=ANALYST,LEDGER",
                "insight.security.after-sales-detail-roles=ANALYST,SERVICE"})
@EnabledIfEnvironmentVariable(named = "INSIGHT_IT", matches = "true")
class MonthlyReleaseIT {
    private static final String BASE = "/api/v1/insight";
    private static final String DATASETS = BASE + "/datasets";
    private static final String IMPORT = DATASETS + "/import";
    private static final String MONTH = "2026-11";
    private static final String RELEASES = DATASETS + "/monthly-releases";
    private final long tenant = ThreadLocalRandom.current().nextLong(1_000_000, Long.MAX_VALUE);
    @Autowired private DatasetImportController imports;
    @Autowired private DatasetController datasets;
    @Autowired private FieldMappingController mappings;
    @Autowired private MetricDefinitionController definitions;
    @Autowired private PackMetricController metrics;
    @Autowired private ReportController reports;
    @Autowired private ReportOutlineController outlines;
    @Autowired private PackActivationService activation;
    @Autowired private ObjectMapper json;
    private MockMvc api;

    @BeforeEach
    void setup(@Autowired MetricFavoriteController favorites) {
        api = MockMvcBuilders.standaloneSetup(imports, datasets, mappings, metrics, definitions, reports, outlines, favorites)
                .addFilters(new AsAuthFilter(role -> new AsClaims(true, role.equals("peer") ? 2L : 1L,
                        role.equals("overlong") ? "r".repeat(129) : "reviewer",
                        role.equals("other") ? tenant + 1 : tenant, "test", "ACTIVE",
                        List.of(switch (role) {
                            case "reader" -> "VIEWER";
                            case "ledger" -> "LEDGER";
                            case "service" -> "SERVICE";
                            default -> "ANALYST";
                        }), Instant.MAX)))
                .setMessageConverters(new StringHttpMessageConverter(), new MappingJackson2HttpMessageConverter(json))
                .build();
    }

    @Test
    void confirmsCostMappingAndPersistsOnlyReviewedRowsAsAnUnpublishedCandidate() throws Exception {
        long cost = upload(CostWorkbookTest.costs(null, 7));
        assertThat(request(get(DATASETS + "/{id}/mappings", cost)).toString())
                .contains("product_code", "material_cost", "labor_cost", "manufacturing_overhead", "CNY")
                .doesNotContain("WAN_CNY", "FEN");
        var version = request(get(DATASETS + "/versions")).get(0);
        assertThat(version.path("status").asText()).isEqualTo("RELEASED");
        assertThat(version.path("rowCount").asInt()).isEqualTo(7);
        assertThat(request(get(DATASETS + "/periods")).path("items")).isEmpty();
        assertThat(request(get(DATASETS + "/default")).isNull()).isTrue();
    }

    @Test
    void confirmsBudgetTargetsAsASeparateMonthlySourceAndComputesRevenueAttainment() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long sales = upload(SalesWorkbookTest.workbook(false));
        long budget = upload(BudgetWorkbookTest.targets(65000, null));
        var release = publish(MONTH, 0, List.of(sales, budget), List.of());
        assertThat(source(release, "budget").path("id").asLong()).isEqualTo(budget);
        assertThat(release.path("missing")).extracting(JsonNode::asText)
                .contains("cost", "expense", "after_sales", "inventory", "picking")
                .doesNotContain("budget");

        var result = request(post(BASE + "/pack-metrics/SALES_REVENUE_ATTAINMENT/execute")
                .param("packCode", "manufacturing")
                .param("period", MONTH)
                .param("datasetVersionId", release.path("datasetVersionId").asText()));
        assertThat(result.path("status").asText()).isEqualTo("COMPUTED");
        assertThat(result.path("numerator").decimalValue()).isEqualByComparingTo("88");
        assertThat(result.path("denominator").decimalValue()).isEqualByComparingTo("65000");
        assertThat(result.path("value").decimalValue()).isEqualByComparingTo("0.001354");
        assertThat(result.at("/basis/sourceVersionIds/budget").asLong()).isEqualTo(budget);

        long zeroBudget = upload(BudgetWorkbookTest.targets(0, null));
        var zeroRelease = publish(MONTH, release.path("datasetVersionId").asLong(),
                List.of(zeroBudget), List.of(sales));
        var zero = request(post(BASE + "/pack-metrics/SALES_REVENUE_ATTAINMENT/execute")
                .param("packCode", "manufacturing")
                .param("period", MONTH)
                .param("datasetVersionId", zeroRelease.path("datasetVersionId").asText()));
        assertThat(zero.path("status").asText()).isEqualTo("NOT_CALCULABLE");
        assertThat(zero.path("reason").asText()).isEqualTo("BUDGET_TARGET_NON_POSITIVE");
        assertThat(zero.path("numerator").decimalValue()).isEqualByComparingTo("88");
        assertThat(zero.path("denominator").decimalValue()).isZero();

        var withoutBudget = publish(MONTH, zeroRelease.path("datasetVersionId").asLong(),
                List.of(), List.of(sales));
        var missing = request(post(BASE + "/pack-metrics/SALES_REVENUE_ATTAINMENT/execute")
                .param("packCode", "manufacturing")
                .param("period", MONTH)
                .param("datasetVersionId", withoutBudget.path("datasetVersionId").asText()));
        assertThat(missing.path("status").asText()).isEqualTo("MISSING_INPUT");
        assertThat(missing.path("reason").asText()).isEqualTo("BUDGET_MISSING");
        assertThat(missing.path("value").isNull()).isTrue();
    }

    @Test
    void combinesAcrossBatchesAndReplacesSevenRowsWithFiveOnlyAfterExplicitConfirmation() throws Exception {
        long october = upload(CostWorkbookTest.costs("2026-10", 2));
        long octoberRelease = publish("2026-10", 0, List.of(october), List.of()).path("datasetVersionId").asLong();
        long sales = upload(SalesWorkbookTest.workbook(false));
        long cost = upload(CostWorkbookTest.costs(MONTH, 7));
        var review = review();
        assertThat(review.path("current").isNull()).isTrue();
        assertThat(review.path("candidates")).hasSize(2);
        var first = publish(MONTH, 0, List.of(sales, cost), List.of());
        long original = first.path("datasetVersionId").asLong();
        assertThat(original).isNotIn(sales, cost);
        var originalCost = source(first, "cost");
        assertThat(originalCost.path("amount").decimalValue()).isEqualByComparingTo("875");
        assertThat(originalCost.path("sheetName").asText()).isEqualTo("Ledger");
        assertThat(originalCost.path("fileName").asText()).isEqualTo("ledger.xlsx");
        assertThat(originalCost.path("batchId")).isNotEqualTo(source(first, "sales").path("batchId"));
        assertThat(source(first, "sales").path("amount").decimalValue()).isEqualByComparingTo("100");
        long correction = upload(CostWorkbookTest.costs(MONTH, 5));
        var before = review();
        assertThat(before.path("current")).isEqualTo(first);
        var replacement = find(before.path("candidates"), "id", String.valueOf(correction));
        assertThat(replacement.path("rowDelta").asLong()).isEqualTo(-2);
        assertThat(replacement.path("amountDelta").decimalValue()).isEqualByComparingTo("-250");
        assertThat(period(MONTH).path("datasetVersionId").asLong()).isEqualTo(original);
        var second = publish(MONTH, original, List.of(correction), List.of(sales));
        assertThat(second.path("datasetVersionId").asLong()).isNotEqualTo(original);
        var updated = source(second, "cost");
        assertThat(updated.path("id").asLong()).isEqualTo(correction);
        assertThat(updated.path("rowCount").asLong()).isEqualTo(5);
        assertThat(updated.path("amount").decimalValue()).isEqualByComparingTo("625");
        assertThat(source(second, "sales").path("carried").asBoolean()).isTrue();
        assertThat(review().path("current")).isEqualTo(second);
        assertThat(request(get(RELEASES + "/{id}", original))).isEqualTo(first);
        assertThat(period(MONTH).path("datasetVersionId")).isEqualTo(second.path("datasetVersionId"));
        assertThat(period(MONTH).path("versions")).hasSize(1);
        assertThat(period("2026-10").path("datasetVersionId").asLong()).isEqualTo(octoberRelease);
    }

    @Test
    void salesMetricsAndReportsUseOnlyTheSelectedSourceAndNeverFallBackWhenOmitted() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long sales = upload(SalesWorkbookTest.workbook(false));
        long cost = upload(CostWorkbookTest.costs(MONTH, 7));
        var first = publish(MONTH, 0, List.of(sales, cost), List.of());
        long version = first.path("datasetVersionId").asLong();
        String revenue = BASE + "/pack-metrics/SALES_REVENUE/execute";
        var result = request(post(revenue).param("packCode", "manufacturing").param("period", MONTH)
                .param("datasetVersionId", String.valueOf(version)));
        assertThat(result.path("value").decimalValue()).isEqualByComparingTo("88");
        assertThat(result.path("datasetVersionId").asLong()).isEqualTo(version);
        assertThat(result.at("/basis/rowCount").asLong()).isEqualTo(2);
        assertThat(result.at("/basis/sourceVersionIds/sales").asLong()).isEqualTo(sales);
        var report = request(post(BASE + "/reports").contentType(MediaType.APPLICATION_JSON).content("""
                {"period":"2026-11","datasetVersionId":%d,"scope":"ALL","sections":["METRICS"],
                 "packCode":"manufacturing","metricResultIds":[%d]}
                """.formatted(version, result.path("id").asLong())));
        var html = html(report);
        assertThat(html).contains("SALES_REVENUE", "88");
        long replacement = upload(CostWorkbookTest.costs(MONTH, 5));
        var next = publish(MONTH, version, List.of(replacement), List.of());
        assertThat(next.path("sources")).hasSize(1);
        assertThat(next.path("missing")).extracting(JsonNode::asText).contains("sales", "expense", "after_sales", "inventory", "picking")
                .doesNotContain("cost");
        var missing = request(post(revenue + "-auto").param("packCode", "manufacturing").param("period", MONTH));
        assertThat(missing.path("status").asText()).isEqualTo("MISSING_INPUT");
        assertThat(missing.path("datasetVersionId")).isEqualTo(next.path("datasetVersionId"));
        assertThat(missing.path("value").isNull()).isTrue();
        reject(post(revenue).param("packCode", "manufacturing").param("period", MONTH)
                .param("datasetVersionId", String.valueOf(sales)));
        assertThat(html(report)).isEqualTo(html);
        assertThat(request(get(RELEASES + "/{id}", version))).isEqualTo(first);
    }

    @Test
    void buyerAndSkuResultsUseOnlySelectedSalesAndRetainTheirSourceWhenSalesAreLaterOmitted() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long sales = upload(SalesWorkbookTest.workbook(true));
        long cost = upload(CostWorkbookTest.costs(MONTH, 7));
        long original = publish(MONTH, 0, List.of(sales, cost), List.of()).path("datasetVersionId").asLong();
        long nextCost = upload(CostWorkbookTest.costs(MONTH, 5));
        var carried = publish(MONTH, original, List.of(nextCost), List.of(sales));
        long version = carried.path("datasetVersionId").asLong();
        assertThat(source(carried, "sales").path("carried").asBoolean()).isTrue();
        for (String code : List.of("REPURCHASE_RATE", "SKU_AVG_CONTRIBUTION")) {
            String path = BASE + "/pack-metrics/" + code + "/execute";
            reject(post(path).param("packCode", "manufacturing").param("period", MONTH)
                    .param("datasetVersionId", String.valueOf(sales)));
            var result = request(post(path).param("packCode", "manufacturing").param("period", MONTH)
                    .param("datasetVersionId", String.valueOf(version)));
            assertThat(result.path("datasetVersionId").asLong()).isEqualTo(version);
            assertThat(result.at("/basis/sourceVersionIds/sales").asLong()).isEqualTo(sales);
            assertThat(result.at("/basis/sourceVersionIds/cost").asLong()).isEqualTo(nextCost);
            assertThat(result.at("/basis/source/sheetName").asText()).isEqualTo("Records");
            assertThat(result.at("/basis/rowCount").asLong()).isEqualTo(2);
            assertThat(result.path("denominator").decimalValue()).isEqualByComparingTo("2");
            assertThat(result.path("value").decimalValue())
                    .isEqualByComparingTo(code.equals("REPURCHASE_RATE") ? "0" : "50");
            api.perform(post(path).param("packCode", "manufacturing").param("period", MONTH)
                            .param("datasetVersionId", String.valueOf(version)).header("Authorization", "Bearer reader"))
                    .andExpect(status().isForbidden());
            api.perform(get(BASE + "/pack-metrics/results/{id}", result.path("id").asLong())
                            .header("Authorization", "Bearer other").header("X-Tenant-Id", tenant))
                    .andExpect(status().isBadRequest());
        }
        var previous = get(BASE + "/pack-metrics/performance").param("packCode", "manufacturing")
                .param("period", MONTH).param("datasetVersionId", String.valueOf(version));
        var snapshots = request(previous);
        assertThat(snapshots).hasSize(2);
        var costOnly = publish(MONTH, version, List.of(), List.of(nextCost));
        for (var snapshot : snapshots) {
            var missing = request(post(BASE + "/pack-metrics/{code}/execute-auto", snapshot.path("metricCode").asText())
                    .param("packCode", "manufacturing").param("period", MONTH));
            assertThat(missing.path("datasetVersionId")).isEqualTo(costOnly.path("datasetVersionId"));
            assertThat(missing.path("status").asText()).isEqualTo("MISSING_INPUT");
            assertThat(missing.path("reason").asText()).contains("sales");
            assertThat(missing.path("value").isNull()).isTrue();
            assertThat(missing.at("/basis/sourceVersionIds").has("sales")).isFalse();
            assertThat(missing.at("/basis/rowCount").asLong()).isZero();
            assertThat(request(get(BASE + "/pack-metrics/results/{id}", snapshot.path("id").asLong())))
                    .isEqualTo(snapshot);
        }
    }

    @Test
    void orderValueOutlineAndPerformanceKeepTheChosenReleaseIdAndCutoffInsteadOfTheLargestSource() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long sales = upload(SalesWorkbookTest.workbook(false));
        long cost = upload(CostWorkbookTest.costs(MONTH, 7));
        var release = publish(MONTH, 0, List.of(sales, cost), List.of());
        var version = period(MONTH).at("/versions/0");
        assertThat(version.path("id")).isEqualTo(release.path("datasetVersionId"));
        assertThat(version.path("asOf").asText()).isEqualTo("2026-11-01");
        var outline = request(post(BASE + "/reports/outline/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"period":"2026-11","perspective":"SALES","datasetVersionId":%d,"sections":["ORDER_VALUE"]}
                        """.formatted(version.path("id").asLong())));
        assertThat(outline.path("datasetVersionId")).isEqualTo(version.path("id"));
        var aov = request(post(BASE + "/pack-metrics/AOV/execute").param("packCode", "manufacturing")
                .param("period", MONTH).param("datasetVersionId", outline.path("datasetVersionId").asText()));
        var performance = request(get(BASE + "/pack-metrics/performance").param("packCode", "manufacturing")
                .param("period", MONTH).param("datasetVersionId", version.path("id").asText()));
        var selected = find(performance, "metricCode", "AOV");
        assertThat(selected.path("id")).isEqualTo(aov.path("id"));
        assertThat(selected.path("datasetVersionId")).isEqualTo(version.path("id"));
        assertThat(selected.path("asOf")).isEqualTo(version.path("asOf"));
        assertThat(selected.path("value").decimalValue()).isEqualByComparingTo("50");
        assertThat(selected.at("/basis/rowCount").asInt()).isEqualTo(2);
        assertThat(selected.at("/basis/sourceVersionIds/sales").asLong()).isEqualTo(sales);
        assertThat(selected.at("/basis/sourceVersionIds/cost").asLong()).isEqualTo(cost);
    }

    @Test
    void anIndependentlyPublishedSalesMonthMustBeCarriedExplicitlyAndCannotBypassTheCombination() throws Exception {
        long sales = upload(SalesWorkbookTest.workbook(false));
        request(post(DATASETS + "/versions/{id}/publish", sales));
        var initial = review().path("current");
        assertThat(initial.path("datasetVersionId").asLong()).isEqualTo(sales);
        assertThat(initial.path("missing")).extracting(JsonNode::asText).contains("cost", "expense", "after_sales", "inventory", "picking")
                .doesNotContain("sales");
        assertThat(period(MONTH).path("datasetVersionId").asLong()).isEqualTo(sales);
        long cost = upload(CostWorkbookTest.costs(MONTH, 7));
        reject(submission(MONTH, sales, List.of(sales, cost), List.of()));
        var combined = publish(MONTH, sales, List.of(cost), List.of(sales));
        long revised = upload(SalesWorkbookTest.workbook(true));
        reject(post(DATASETS + "/versions/{id}/publish", revised));
        reject(post(DATASETS + "/versions/publish").contentType(MediaType.APPLICATION_JSON)
                .content("{\"ids\":[" + revised + "," + sales + "]}"));
        reject(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(DATASETS + "/{id}/mappings", sales)
                .contentType(MediaType.APPLICATION_JSON).content("[]"));
        assertThat(review().path("current")).isEqualTo(combined);
    }

    @Test
    void rejectsConflictingInvalidAndUnauthorizedSourcesWithoutPublishingAnyPartOfTheRequest() throws Exception {
        long sales = upload(SalesWorkbookTest.workbook(false));
        long cost = upload(CostWorkbookTest.costs(MONTH, 7));
        long other = upload(CostWorkbookTest.costs("2026-10", 5));
        long correction = upload(CostWorkbookTest.costs(MONTH, 5));
        var first = publish(MONTH, 0, List.of(sales, cost), List.of());
        long base = first.path("datasetVersionId").asLong();
        reject(submission(MONTH, base, List.of(cost, correction), List.of()));
        reject(submission(MONTH, base, List.of(other), List.of(sales)));
        reject(submission(MONTH, base, List.of(correction), List.of(cost)));
        reject(submission(MONTH, base, List.of(), List.of(correction)));
        reject(submission(MONTH, base, List.of(), List.of()));
        reject(submission(MONTH, base, List.of(correction, correction), List.of()));
        reject(submission(MONTH, base, List.of(correction, -1L), List.of()));
        api.perform(submission(MONTH, 0, List.of(correction), List.of()).header("Authorization", "Bearer other")
                        .header("X-Tenant-Id", tenant)).andExpect(status().isBadRequest());
        api.perform(get(RELEASES + "/{id}", base).header("Authorization", "Bearer other"))
                .andExpect(status().isBadRequest());
        api.perform(submission(MONTH, base, List.of(correction), List.of()).header("Authorization", "Bearer reader"))
                .andExpect(status().isForbidden());
        request(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(DATASETS + "/{id}/mappings", correction)
                .contentType(MediaType.APPLICATION_JSON).content("[]"));
        reject(submission(MONTH, base, List.of(correction), List.of(sales)));
        assertThat(review().path("current")).isEqualTo(first);
        assertThat(review().path("history")).hasSize(1);
        assertThat(find(request(get(DATASETS + "/versions")), "id", String.valueOf(correction)).path("status").asText())
                .isEqualTo("RELEASED");
    }

    @Test
    void aFailedReleaseWriteRollsBackCandidatePromotionAndKeepsThePriorSelection() throws Exception {
        long cost = upload(CostWorkbookTest.costs(MONTH, 7));
        var first = publish(MONTH, 0, List.of(cost), List.of());
        long replacement = upload(CostWorkbookTest.costs(MONTH, 5));
        long base = first.path("datasetVersionId").asLong();
        // A trusted identity with an overlong display name forces a real storage failure after source promotion.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> api.perform(
                submission(MONTH, base, List.of(replacement), List.of()).header("Authorization", "Bearer overlong")))
                .hasRootCauseInstanceOf(org.postgresql.util.PSQLException.class);
        assertThat(review().path("current")).isEqualTo(first);
        assertThat(review().path("history")).hasSize(1);
        assertThat(find(request(get(DATASETS + "/versions")), "id", String.valueOf(replacement)).path("status").asText())
                .isEqualTo("RELEASED");
        var retried = publish(MONTH, base, List.of(replacement), List.of());
        assertThat(source(retried, "cost").path("amount").decimalValue()).isEqualByComparingTo("625");
    }

    @Test
    void concurrentDuplicateConfirmationReturnsTheSameVersionAndStaleResubmissionCannotRevertIt() throws Exception {
        long cost = upload(CostWorkbookTest.costs(MONTH, 7));
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var start = new java.util.concurrent.CyclicBarrier(2);
            java.util.concurrent.Callable<JsonNode> submit = () -> {
                start.await();
                return publish(MONTH, 0, List.of(cost), List.of());
            };
            var a = pool.submit(submit);
            var b = pool.submit(submit);
            var first = a.get();
            assertThat(b.get()).isEqualTo(first);
            assertThat(review().path("history")).hasSize(1);
            long correction = upload(CostWorkbookTest.costs(MONTH, 5));
            var second = publish(MONTH, first.path("datasetVersionId").asLong(), List.of(correction), List.of());
            reject(submission(MONTH, 0, List.of(cost), List.of()));
            assertThat(review().path("current")).isEqualTo(second);
            assertThat(review().path("history")).hasSize(2);
        }
    }

    private void reject(MockHttpServletRequestBuilder request) throws Exception {
        api.perform(request.header("Authorization", "Bearer reviewer")).andExpect(status().isBadRequest());
    }

    private String html(JsonNode report) throws Exception {
        return api.perform(get(BASE + "/reports/{id}/html", report.path("id").asLong())
                .header("Authorization", "Bearer reviewer")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static JsonNode find(JsonNode items, String field, String value) {
        for (var item : items) if (value.equals(item.path(field).asText())) return item;
        throw new AssertionError("missing " + field + "=" + value + " in " + items);
    }

    private static JsonNode source(JsonNode release, String table) {
        return find(release.path("sources"), "tableType", table);
    }

    private JsonNode period(String period) throws Exception {
        return find(request(get(DATASETS + "/periods")).path("items"), "period", period);
    }

    private JsonNode review() throws Exception {
        return request(get(RELEASES).param("period", MONTH));
    }

    private JsonNode publish(String period, long base, List<Long> ids, List<Long> carry) throws Exception {
        return request(submission(period, base, ids, carry));
    }

    private MockHttpServletRequestBuilder submission(String period, long base, List<Long> ids, List<Long> carry)
            throws Exception {
        return post(RELEASES).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(
                java.util.Map.of("period", period, "baseVersionId", base, "ids", ids, "carryIds", carry)));
    }

    @Test
    void splitWorkbookReleasesOnlyTheConfirmedMonthAndReplacesSalesWithoutImplicitCost() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long octoberSales = upload(SalesWorkbookTest.multiMonth(false));
        assertThat(request(get(DATASETS + "/periods")).path("items")).isEmpty();
        request(post(DATASETS + "/versions/{id}/publish", octoberSales));
        assertThat(request(get(DATASETS + "/periods")).path("periods").toString()).isEqualTo("[\"2026-10\"]");
        var october = request(get(RELEASES).param("period", "2026-10")).path("current");
        assertThat(source(october, "sales").path("amount").decimalValue()).isEqualByComparingTo("360");
        assertThat(source(october, "sales").path("sheetName").asText()).isEqualTo("Sales");
        var november = review().path("candidates").get(0);
        assertThat(november.path("amount").decimalValue()).isEqualByComparingTo("180");
        long novemberSales = november.path("id").asLong();
        String revenue = BASE + "/pack-metrics/SALES_REVENUE/execute";
        reject(post(revenue).param("packCode", "manufacturing").param("period", MONTH)
                .param("datasetVersionId", String.valueOf(novemberSales)));
        long cost = upload(CostWorkbookTest.costs(MONTH, 7));
        var first = publish(MONTH, 0, List.of(cost, novemberSales), List.of());
        long sales = upload(SalesWorkbookTest.workbook(false));
        assertThat(review().path("current")).isEqualTo(first);
        var revised = publish(MONTH, first.path("datasetVersionId").asLong(), List.of(sales), List.of());
        assertThat(revised.path("missing")).extracting(JsonNode::asText).contains("cost", "expense", "after_sales", "inventory", "picking")
                .doesNotContain("sales");
        var result = request(post(revenue + "-auto").param("packCode", "manufacturing").param("period", MONTH));
        assertThat(result.path("value").decimalValue()).isEqualByComparingTo("88");
        assertThat(result.at("/basis/sourceVersionIds").has("cost")).isFalse();
        assertThat(period("2026-10").path("datasetVersionId").asLong()).isEqualTo(octoberSales);
    }

    @Test
    void computesOnlyManufacturingComponentsAndDistinguishesAbsentSalesFromZeroRevenue() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long cost = upload(CostWorkbookTest.novemberCosts());
        long version = publish(MONTH, 0, List.of(cost), List.of()).path("datasetVersionId").asLong();
        var result = execute("DIRECT_COST", version);
        assertThat(result.path("value").decimalValue()).isEqualByComparingTo("47552");
        assertThat(result.path("unit").asText()).isEqualTo("CNY");
        assertThat(result.at("/basis/rowCount").asInt()).isEqualTo(7);
        assertThat(result.at("/basis/sourceVersionIds/cost").asLong()).isEqualTo(cost);
        var detail = request(get(BASE + "/pack-metrics/results/{id}", result.path("id").asLong()));
        assertThat(detail.at("/basis/inputs/material_cost").decimalValue()).isEqualByComparingTo("33296");
        assertThat(detail.at("/basis/inputs/labor_cost").decimalValue()).isEqualByComparingTo("3810");
        assertThat(detail.at("/basis/inputs/manufacturing_overhead").decimalValue()).isEqualByComparingTo("10446");
        var missing = execute("GROSS_MARGIN", version);
        assertThat(missing.path("status").asText()).isEqualTo("MISSING_INPUT");
        assertThat(missing.path("reason").asText()).isEqualTo("sales");
        assertThat(missing.path("value").isNull()).isTrue();

        long refunded = upload(sales(2500, 2500));
        long next = publish(MONTH, version, List.of(refunded), List.of(cost)).path("datasetVersionId").asLong();
        var zero = execute("GROSS_MARGIN", next);
        assertThat(zero.path("status").asText()).isEqualTo("NOT_CALCULABLE");
        assertThat(zero.path("reason").asText()).isEqualTo("ZERO_DENOMINATOR");
        assertThat(zero.path("denominator").decimalValue()).isZero();
        assertThat(zero.path("value").isNull()).isTrue();
    }

    @Test
    void correctedCostsRequireExplicitSalesCarryAndNeverChangeTheReviewedReport() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long sales = upload(SalesWorkbookIT.novemberSales(true));
        long cost = upload(CostWorkbookTest.novemberCosts());
        long original = publish(MONTH, 0, List.of(cost, sales), List.of()).path("datasetVersionId").asLong();
        var direct = execute("DIRECT_COST", original);
        var margin = execute("GROSS_MARGIN", original);
        assertThat(margin.path("value").decimalValue()).isEqualByComparingTo("0.225626");
        assertThat(margin.path("numerator").decimalValue()).isEqualByComparingTo("13855");
        assertThat(margin.path("denominator").decimalValue()).isEqualByComparingTo("61407");
        assertThat(margin.at("/basis/rowCount").asInt()).isEqualTo(18);
        assertThat(margin.at("/basis/inputs/countDistinctPaid(order_no)").asInt()).isEqualTo(10);
        assertThat(margin.at("/basis/inputs/gross_gmv").decimalValue()).isEqualByComparingTo("71890");
        assertThat(margin.at("/basis/inputs/refund_amount").decimalValue()).isEqualByComparingTo("2500");
        assertThat(margin.at("/basis/inputs/metric(SALES_REVENUE)").decimalValue()).isEqualByComparingTo("61407");
        assertThat(margin.at("/basis/inputs/metric(DIRECT_COST)").decimalValue()).isEqualByComparingTo("47552");
        assertThat(margin.at("/basis/sourceVersionIds/cost").asLong()).isEqualTo(cost);
        assertThat(margin.at("/basis/sourceVersionIds/sales").asLong()).isEqualTo(sales);
        var performance = request(get(BASE + "/pack-metrics/performance").param("packCode", "manufacturing")
                .param("period", MONTH).param("datasetVersionId", Long.toString(original)));
        assertThat(find(performance, "metricCode", "GROSS_MARGIN").path("id")).isEqualTo(margin.path("id"));
        var report = request(post(BASE + "/reports").contentType(MediaType.APPLICATION_JSON).content("""
                {"period":"2026-11","datasetVersionId":%d,"scope":"ALL","sections":["METRICS"],"packCode":"manufacturing"}
                """.formatted(original)));
        String firstHtml = html(report);
        assertThat(firstHtml).contains("DIRECT_COST</td><td>47552", "GROSS_MARGIN</td><td>22.56%")
                .doesNotContain("Part-6", "Paid-1", "Buyer");

        long revision = upload(CostWorkbookTest.costs(MONTH, 5));
        assertThat(period(MONTH).path("datasetVersionId").asLong()).isEqualTo(original);
        long updated = publish(MONTH, original, List.of(revision), List.of(sales)).path("datasetVersionId").asLong();
        assertThat(execute("DIRECT_COST", updated).path("value").decimalValue()).isEqualByComparingTo("625");
        var revised = execute("GROSS_MARGIN", updated);
        assertThat(revised.path("value").decimalValue()).isEqualByComparingTo("0.989822");
        assertThat(revised.at("/basis/sourceVersionIds/cost").asLong()).isEqualTo(revision);
        assertThat(revised.at("/basis/sourceVersionIds/sales").asLong()).isEqualTo(sales);
        assertThat(revised.path("denominator").decimalValue()).isEqualByComparingTo("61407");
        long onlyCost = publish(MONTH, updated, List.of(), List.of(revision)).path("datasetVersionId").asLong();
        assertThat(execute("GROSS_MARGIN", onlyCost).path("status").asText()).isEqualTo("MISSING_INPUT");
        var history = request(get(BASE + "/reports/{id}", report.path("id").asLong()));
        var frozen = json.readTree(history.path("jsonBody").asText()).path("metrics");
        assertThat(find(frozen, "code", "DIRECT_COST").path("resultId")).isEqualTo(direct.path("id"));
        var oldMargin = find(frozen, "code", "GROSS_MARGIN");
        assertThat(oldMargin.path("resultId")).isEqualTo(margin.path("id"));
        assertThat(oldMargin.at("/basis/sourceVersionIds/cost").asLong()).isEqualTo(cost);
        assertThat(oldMargin.path("value").decimalValue()).isEqualByComparingTo("0.225626");
        assertThat(html(history)).isEqualTo(firstHtml);
    }

    @Test
    void salesOnlyNeverBorrowsCostsAndAZeroGrossProfitRemainsAComputedRatio() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long october = upload(CostWorkbookTest.costs("2026-10", 2));
        publish("2026-10", 0, List.of(october), List.of());
        long sales = upload(sales(706, 0));
        long candidate = upload(CostWorkbookTest.costs(MONTH, 5));
        long onlySales = publish(MONTH, 0, List.of(sales), List.of()).path("datasetVersionId").asLong();
        for (String code : List.of("DIRECT_COST", "GROSS_MARGIN")) {
            var result = execute(code, onlySales);
            assertThat(result.path("status").asText()).isEqualTo("MISSING_INPUT");
            assertThat(result.path("reason").asText()).isEqualTo("cost");
            assertThat(result.path("value").isNull()).isTrue();
            assertThat(result.at("/basis/sourceVersionIds").has("cost")).isFalse();
            reject(post(BASE + "/pack-metrics/{code}/execute-auto", code).param("packCode", "manufacturing"));
        }
        long combined = publish(MONTH, onlySales, List.of(candidate), List.of(sales)).path("datasetVersionId").asLong();
        var margin = execute("GROSS_MARGIN", combined);
        assertThat(margin.path("status").asText()).isEqualTo("COMPUTED");
        assertThat(margin.path("value").isNumber()).isTrue();
        assertThat(margin.path("value").decimalValue()).isZero();
        assertThat(margin.path("denominator").decimalValue()).isEqualByComparingTo("625");
        var direct = execute("DIRECT_COST", combined);
        assertThat(direct.at("/basis/rowCount").asLong()).isEqualTo(5);
        assertThat(direct.at("/basis/source/fileName").asText()).isEqualTo("ledger.xlsx");
        assertThat(direct.at("/basis/source/sheetName").asText()).isEqualTo("Ledger");
    }

    @Test
    void costRowsFollowTheSavedResultAndCurrentDetailPermissionsNotTheCurrentRelease() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long sales = upload(sales(71890, 2500));
        long cost = upload(CostWorkbookTest.novemberCosts());
        long release = publish(MONTH, 0, List.of(cost, sales), List.of()).path("datasetVersionId").asLong();
        var direct = execute("DIRECT_COST", release);
        var margin = execute("GROSS_MARGIN", release);
        var revenue = execute("SALES_REVENUE", release);
        long correction = upload(CostWorkbookTest.costs(MONTH, 5));
        long updated = publish(MONTH, release, List.of(correction), List.of(sales)).path("datasetVersionId").asLong();
        String rows = BASE + "/pack-metrics/results/{id}/cost-rows";
        for (var result : List.of(direct, margin)) {
            long id = result.path("id").asLong();
            var page = request(get(rows, id).param("page", "2").param("size", "4"));
            assertThat(page.path("resultId").asLong()).isEqualTo(id);
            assertThat(page.path("datasetVersionId").asLong()).isEqualTo(release);
            assertThat(page.path("costVersionId").asLong()).isEqualTo(cost);
            assertThat(page.path("period").asText()).isEqualTo(MONTH);
            assertThat(page.path("asOf").asText()).isEqualTo("2026-11-01");
            assertThat(page.at("/source/fileName").asText()).isEqualTo("factory.xlsx");
            assertThat(page.at("/source/sheetName").asText()).isEqualTo("Factory");
            assertThat(page.path("total").asInt()).isEqualTo(7);
            assertThat(page.path("rows")).hasSize(3);
            assertThat(page.at("/rows/0/rowNo").asInt()).isEqualTo(7);
            var last = page.at("/rows/2");
            assertThat(last.path("rowNo").asInt()).isEqualTo(9);
            assertThat(last.path("productCode").asText()).isEqualTo("Part-6");
            assertThat(last.path("materialCost").decimalValue()).isEqualByComparingTo("6296");
            assertThat(last.path("laborCost").decimalValue()).isEqualByComparingTo("810");
            assertThat(last.path("manufacturingOverhead").decimalValue()).isEqualByComparingTo("1446");
            assertThat(page.toString()).doesNotContain("Buyer", "Paid-1", "cost_of_sales");
            assertThat(result.toString()).doesNotContain("Part-6", "Paid-1");
            api.perform(get(rows, id).header("Authorization", "Bearer other").header("X-Tenant-Id", tenant))
                    .andExpect(status().isBadRequest());
            api.perform(get(rows, id).header("Authorization", "Bearer reader")).andExpect(status().isForbidden());
            api.perform(get(rows, id)).andExpect(status().isUnauthorized());
            reject(get(rows, id).param("page", "0"));
            reject(get(rows, id).param("size", "10000"));
        }
        reject(get(rows, revenue.path("id").asLong()));
        var revised = execute("DIRECT_COST", updated);
        var newRows = request(get(rows, revised.path("id").asLong()));
        assertThat(newRows.path("rows")).hasSize(5);
        assertThat(newRows.at("/rows/0/rowNo").asInt()).isEqualTo(4);
        assertThat(newRows.at("/rows/0/materialCost").decimalValue()).isEqualByComparingTo("100");
        assertThat(newRows.at("/rows/0/laborCost").decimalValue()).isEqualByComparingTo("20");
    }

    @Test
    void aTenantFormulaOverrideCannotTurnTaxInclusiveSalesIntoApprovedGrossMargin() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long sales = upload(sales(71890, 2500));
        long cost = upload(CostWorkbookTest.novemberCosts());
        long version = publish(MONTH, 0, List.of(sales, cost), List.of()).path("datasetVersionId").asLong();
        var approved = execute("GROSS_MARGIN", version);
        var catalog = request(get(BASE + "/pack-metrics/definitions").param("packCode", "manufacturing"));
        var revenue = find(catalog, "code", "SALES_REVENUE");
        request(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put(BASE + "/metric-definitions/{id}", revenue.path("id").asLong()).param("packCode", "manufacturing")
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"code":"SALES_REVENUE","name":"Gross sales","unit":"CNY","aggregation":"SUM",
                         "formula":"sumPaid(gross_gmv)"}
                        """));
        reject(post(BASE + "/pack-metrics/GROSS_MARGIN/execute").param("packCode", "manufacturing")
                .param("period", MONTH).param("datasetVersionId", Long.toString(version)));
        assertThat(execute("DIRECT_COST", version).path("value").decimalValue()).isEqualByComparingTo("47552");
        var saved = request(get(BASE + "/pack-metrics/results/{id}", approved.path("id").asLong()));
        assertThat(saved.path("value").decimalValue()).isEqualByComparingTo("0.225626");
        assertThat(saved.path("denominator").decimalValue()).isEqualByComparingTo("61407");
    }

    @Test
    void reviewsExpensesAndServiceSeparatelyAndRequiresExplicitCarryEvenAcrossBatches() throws Exception {
        long expense = upload(ExpenseWorkbookTest.expenses(1800, 2671));
        long service = upload(ExpenseWorkbookTest.service(600));
        assertThat(request(get(DATASETS + "/periods")).path("items")).isEmpty();
        var candidates = review().path("candidates");
        assertThat(find(candidates, "tableType", "expense").path("amount").decimalValue()).isEqualByComparingTo("10571");
        assertThat(find(candidates, "tableType", "after_sales").path("amount").decimalValue()).isEqualByComparingTo("600");
        assertThat(request(get(DATASETS + "/{id}/mappings", expense)).toString())
                .contains("expense_subject", "expense_type", "expense_amount", "CNY").doesNotContain("FEN");
        var first = publish(MONTH, 0, List.of(expense, service), List.of());
        assertThat(source(first, "expense").path("rowCount").asInt()).isEqualTo(9);
        assertThat(source(first, "after_sales").path("rowCount").asInt()).isEqualTo(2);
        long base = first.path("datasetVersionId").asLong();
        long replacement = upload(ExpenseWorkbookTest.expenses(1900, 2671));
        assertThat(find(review().path("candidates"), "id", String.valueOf(replacement))
                .path("amountDelta").decimalValue()).isEqualByComparingTo("100");
        reject(submission(MONTH, base, List.of(replacement), List.of(expense)));
        var second = publish(MONTH, base, List.of(replacement), List.of());
        assertThat(second.path("missing").toString()).contains("after_sales").doesNotContain("expense");
        assertThat(request(get(RELEASES + "/{id}", base))).isEqualTo(first);
    }

    @Test
    void calculatesSixVariableExpensesAndReconcilesServiceOnceAgainstTheSameProfitInputs() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long sales = upload(sales(71890, 2500));
        long cost = upload(CostWorkbookTest.novemberCosts());
        long expense = upload(ExpenseWorkbookTest.expenses(1800, 2671));
        long afterSales = upload(ExpenseWorkbookTest.service(600));
        long version = publish(MONTH, 0, List.of(sales, cost, expense, afterSales), List.of())
                .path("datasetVersionId").asLong();
        var variable = execute("VARIABLE_COST", version);
        var rate = execute("EXPENSE_RATE", version);
        var profit = execute("OPERATING_PROFIT", version);
        for (var result : List.of(variable, rate, profit)) {
            assertThat(result.path("status").asText()).isEqualTo("COMPUTED");
            assertThat(result.path("datasetVersionId").asLong()).isEqualTo(version);
            assertThat(result.at("/basis/sourceVersionIds/expense").asLong()).isEqualTo(expense);
            assertThat(result.at("/basis/sourceVersionIds/after_sales").asLong()).isEqualTo(afterSales);
            var inputs = result.at("/basis/inputs");
            assertThat(inputs.path("platform_fee").decimalValue()).isEqualByComparingTo("1800");
            assertThat(inputs.path("promotion_fee").decimalValue()).isEqualByComparingTo("2000");
            assertThat(inputs.path("packaging_fee").decimalValue()).isEqualByComparingTo("600");
            assertThat(inputs.path("logistics_fee").decimalValue()).isEqualByComparingTo("1000");
            assertThat(inputs.path("after_sales_expense").decimalValue()).isEqualByComparingTo("600");
            assertThat(inputs.path("selling_expense").decimalValue()).isEqualByComparingTo("1500");
            assertThat(inputs.path("after_sales_fee").decimalValue()).isEqualByComparingTo("600");
            assertThat(inputs.path("after_sales_difference").isNumber()).isTrue();
            assertThat(inputs.path("after_sales_difference").decimalValue()).isZero();
            assertThat(result.toString()).doesNotContain("Ticket-20261001", "办公室租金");
        }
        assertThat(variable.path("value").decimalValue()).isEqualByComparingTo("7500");
        assertThat(rate.path("numerator").decimalValue()).isEqualByComparingTo("7500");
        assertThat(rate.path("denominator").decimalValue()).isEqualByComparingTo("61407");
        assertThat(rate.path("value").decimalValue()).isEqualByComparingTo("0.122136");
        assertThat(profit.at("/basis/inputs/metric(SALES_REVENUE)").decimalValue()).isEqualByComparingTo("61407");
        assertThat(profit.at("/basis/inputs/metric(DIRECT_COST)").decimalValue()).isEqualByComparingTo("47552");
        assertThat(profit.at("/basis/inputs/metric(VARIABLE_COST)").decimalValue()).isEqualByComparingTo("7500");
        assertThat(profit.at("/basis/inputs/management_expense").decimalValue()).isEqualByComparingTo("2671");
        assertThat(profit.path("value").decimalValue()).isEqualByComparingTo("3684");
    }

    @Test
    void correctionChangesOnlyNewProfitAndAuthorizedRecordsStayPinnedToEachOriginalLedger() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long sales = upload(SalesWorkbookIT.novemberSales(true));
        long cost = upload(CostWorkbookTest.novemberCosts());
        long expense = upload(ExpenseWorkbookTest.expenses(1800, 2671));
        long service = upload(ExpenseWorkbookTest.service(630));
        long version = publish(MONTH, 0, List.of(sales, cost, expense, service), List.of()).path("datasetVersionId").asLong();
        var rate = execute("EXPENSE_RATE", version);
        var profit = execute("OPERATING_PROFIT", version);
        var variable = execute("VARIABLE_COST", version);
        assertThat(profit.path("value").decimalValue()).isEqualByComparingTo("3684");
        assertThat(profit.at("/basis/inputs/after_sales_difference").decimalValue()).isEqualByComparingTo("-30");
        var performance = request(get(BASE + "/pack-metrics/performance").param("packCode", "manufacturing")
                .param("period", MONTH).param("datasetVersionId", Long.toString(version)));
        assertThat(find(performance, "metricCode", "OPERATING_PROFIT").path("id")).isEqualTo(profit.path("id"));
        var report = request(post(BASE + "/reports").contentType(MediaType.APPLICATION_JSON).content("""
                {"period":"2026-11","datasetVersionId":%d,"scope":"ALL","sections":["METRICS"],"packCode":"manufacturing"}
                """.formatted(version)));
        String document = html(report);
        assertThat(document).contains("VARIABLE_COST</td><td>7500", "EXPENSE_RATE</td><td>12.21%",
                "OPERATING_PROFIT</td><td>3684").doesNotContain("Ticket-202610", "办公室租金");
        long corrected = upload(ExpenseWorkbookTest.expenses(1900, 2671));
        long revised = publish(MONTH, version, List.of(corrected), List.of(sales, cost)).path("datasetVersionId").asLong();
        var updated = execute("OPERATING_PROFIT", revised);
        assertThat(updated.path("value").decimalValue()).isEqualByComparingTo("3584");
        assertThat(updated.at("/basis/inputs").has("after_sales_fee")).isFalse();
        assertThat(updated.at("/basis/inputs").has("after_sales_difference")).isFalse();
        assertThat(execute("VARIABLE_COST", revised).path("value").decimalValue()).isEqualByComparingTo("7600");
        assertThat(execute("EXPENSE_RATE", revised).path("value").decimalValue()).isEqualByComparingTo("0.123764");
        assertThat(html(report)).isEqualTo(document);
        var saved = request(get(BASE + "/pack-metrics/results/{id}", profit.path("id").asLong()));
        assertThat(saved.at("/basis/inputs/after_sales_difference").decimalValue()).isEqualByComparingTo("-30");
        assertThat(saved.path("value").decimalValue()).isEqualByComparingTo("3684");

        String rows = BASE + "/pack-metrics/results/{id}/expense-rows";
        long id = profit.path("id").asLong();
        var booked = request(get(rows, id).param("component", "after_sales_expense").param("page", "2").param("size", "1"));
        assertThat(booked.path("resultId").asLong()).isEqualTo(id);
        assertThat(booked.path("datasetVersionId").asLong()).isEqualTo(version);
        assertThat(booked.path("sourceVersionId").asLong()).isEqualTo(expense);
        assertThat(booked.path("total").asInt()).isEqualTo(2);
        assertThat(booked.at("/rows/0/rowNo").asInt()).isEqualTo(9);
        assertThat(booked.at("/rows/0/amount").decimalValue()).isEqualByComparingTo("500");
        assertThat(booked.at("/rows/0/subject").asText()).isEqualTo("售后费用");
        assertThat(booked.at("/rows/0/type").asText()).isEqualTo("可变");
        assertThat(booked.at("/source/sheetName").asText()).isEqualTo("Ledger");
        var tickets = request(get(rows, rate.path("id").asLong()).param("component", "after_sales_fee"));
        assertThat(tickets.path("sourceVersionId").asLong()).isEqualTo(service);
        assertThat(tickets.at("/rows/1/serviceNo").asText()).isEqualTo("Ticket-20261002");
        assertThat(tickets.at("/rows/1/amount").decimalValue()).isEqualByComparingTo("430");
        assertThat(request(get(rows, id).param("component", "management_expense"))
                .at("/rows/0/subject").asText()).isEqualTo("办公室租金");
        assertThat(request(get(rows, updated.path("id").asLong()).param("component", "platform_fee"))
                .at("/rows/0/amount").decimalValue()).isEqualByComparingTo("1900");
        reject(get(rows, variable.path("id").asLong()).param("component", "management_expense"));
        reject(get(rows, updated.path("id").asLong()).param("component", "after_sales_fee"));
        reject(get(rows, id).param("component", "excluded"));
        reject(get(rows, id).param("component", "platform_fee").param("size", "101"));
        verifyExpensePermissions(rows, id);
    }

    private void verifyExpensePermissions(String rows, long id) throws Exception {
        api.perform(get(rows, id).param("component", "platform_fee")).andExpect(status().isUnauthorized());
        api.perform(get(rows, id).param("component", "platform_fee").header("Authorization", "Bearer other")
                .header("X-Tenant-Id", tenant)).andExpect(status().isBadRequest());
        api.perform(get(rows, id).param("component", "platform_fee").header("Authorization", "Bearer reader"))
                .andExpect(status().isForbidden());
        api.perform(get(rows, id).param("component", "platform_fee").header("Authorization", "Bearer service"))
                .andExpect(status().isForbidden());
        api.perform(get(rows, id).param("component", "after_sales_fee").header("Authorization", "Bearer ledger"))
                .andExpect(status().isForbidden());
        api.perform(get(rows, id).param("component", "after_sales_fee").header("Authorization", "Bearer service"))
                .andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .header().string("Cache-Control", "no-store"));
    }

    @Test
    void distinguishesMissingManagementFromZeroAndNeverTreatsTicketsAsBookedExpenses() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long sales = upload(sales(71890, 2500));
        long cost = upload(CostWorkbookTest.novemberCosts());
        long expense = upload(ExpenseWorkbookTest.expenses(1800, null));
        long service = upload(ExpenseWorkbookTest.service(600));
        long version = publish(MONTH, 0, List.of(sales, cost, expense, service), List.of()).path("datasetVersionId").asLong();
        var missing = execute("OPERATING_PROFIT", version);
        assertThat(missing.path("status").asText()).isEqualTo("MISSING_INPUT");
        assertThat(missing.path("reason").asText()).isEqualTo("management_expense");
        assertThat(missing.path("value").isNull()).isTrue();
        assertThat(missing.at("/basis/inputs/metric(VARIABLE_COST)").decimalValue()).isEqualByComparingTo("7500");
        assertThat(execute("EXPENSE_RATE", version).path("value").decimalValue()).isEqualByComparingTo("0.122136");
        long noExpense = publish(MONTH, version, List.of(), List.of(sales, cost, service)).path("datasetVersionId").asLong();
        for (var code : List.of("VARIABLE_COST", "EXPENSE_RATE", "OPERATING_PROFIT")) {
            var result = execute(code, noExpense);
            assertThat(result.path("status").asText()).isEqualTo("MISSING_INPUT");
            assertThat(result.path("reason").asText()).isEqualTo("expense");
            assertThat(result.at("/basis/inputs/after_sales_fee").decimalValue()).isEqualByComparingTo("600");
            assertThat(result.path("value").isNull()).isTrue();
            reject(post(BASE + "/pack-metrics/{code}/execute-auto", code).param("packCode", "manufacturing"));
            reject(post(BASE + "/pack-metrics/{code}/execute", code).param("packCode", "manufacturing")
                    .param("period", MONTH).param("datasetVersionId", Long.toString(expense)));
        }
        long zero = upload(ExpenseWorkbookTest.expenses(1800, 0));
        long corrected = publish(MONTH, noExpense, List.of(zero), List.of(sales, cost)).path("datasetVersionId").asLong();
        var profit = execute("OPERATING_PROFIT", corrected);
        assertThat(profit.path("value").decimalValue()).isEqualByComparingTo("6355");
        assertThat(profit.at("/basis/inputs/management_expense").isNumber()).isTrue();
        assertThat(profit.at("/basis/inputs/management_expense").decimalValue()).isZero();
        var costRows = request(get(BASE + "/pack-metrics/results/{id}/cost-rows", profit.path("id").asLong()));
        assertThat(costRows.path("costVersionId").asLong()).isEqualTo(cost);
    }

    @Test
    void negativeProfitRemainsARealAmountWhenZeroRevenueOnlyPreventsTheRatio() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long sales = upload(sales(800, 800));
        long cost = upload(CostWorkbookTest.novemberCosts());
        long expense = upload(ExpenseWorkbookTest.expenses(1800, 2671));
        long version = publish(MONTH, 0, List.of(sales, cost, expense), List.of()).path("datasetVersionId").asLong();
        var ratio = execute("EXPENSE_RATE", version);
        assertThat(ratio.path("status").asText()).isEqualTo("NOT_CALCULABLE");
        assertThat(ratio.path("reason").asText()).isEqualTo("ZERO_DENOMINATOR");
        assertThat(ratio.path("value").isNull()).isTrue();
        assertThat(ratio.path("numerator").decimalValue()).isEqualByComparingTo("7500");
        assertThat(ratio.path("denominator").isNumber()).isTrue();
        assertThat(ratio.path("denominator").decimalValue()).isZero();
        var loss = execute("OPERATING_PROFIT", version);
        assertThat(loss.path("status").asText()).isEqualTo("COMPUTED");
        assertThat(loss.path("value").decimalValue()).isEqualByComparingTo("-57723");
        long onlyExpense = publish(MONTH, version, List.of(), List.of(expense)).path("datasetVersionId").asLong();
        assertThat(execute("VARIABLE_COST", onlyExpense).path("value").decimalValue()).isEqualByComparingTo("7500");
        assertThat(execute("EXPENSE_RATE", onlyExpense).path("reason").asText()).isEqualTo("sales");
        assertThat(execute("OPERATING_PROFIT", onlyExpense).path("reason").asText()).isEqualTo("cost, sales");
    }

    @Test
    void explicitZeroAfterSalesIsDifferentFromAnOmittedAccountEvenWhenServiceTicketsExist() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long sales = upload(sales(71890, 2500));
        long service = upload(ExpenseWorkbookTest.service(600));
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
            var sheet = book.createSheet("Ledger");
            SalesWorkbookTest.row(sheet, 1, "费用科目", "科目类型", "金额（元）");
            int number = 2;
            for (String subject : List.of("平台扣费", "推广投流", "包装", "物流", "销售费用")) {
                SalesWorkbookTest.row(sheet, number++, subject, "可变费用", 0);
            }
            long incomplete = upload(SalesWorkbookTest.file(book));
            long version = publish(MONTH, 0, List.of(sales, service, incomplete), List.of()).path("datasetVersionId").asLong();
            var missing = execute("VARIABLE_COST", version);
            assertThat(missing.path("reason").asText()).isEqualTo("after_sales_expense");
            assertThat(missing.path("value").isNull()).isTrue();
            assertThat(missing.at("/basis/inputs").has("after_sales_difference")).isFalse();
            SalesWorkbookTest.row(sheet, number, "售后", "可变费用", 0);
            long complete = upload(SalesWorkbookTest.file(book));
            long updated = publish(MONTH, version, List.of(complete), List.of(sales, service)).path("datasetVersionId").asLong();
            var rate = execute("EXPENSE_RATE", updated);
            assertThat(rate.path("status").asText()).isEqualTo("COMPUTED");
            assertThat(rate.path("value").isNumber()).isTrue();
            assertThat(rate.path("value").decimalValue()).isZero();
            assertThat(rate.at("/basis/inputs/after_sales_difference").decimalValue()).isEqualByComparingTo("-600");
        }
    }

    @Test
    void fulfillmentSheetsRequireExplicitSelectionAndNeverExposeStandaloneCandidates() throws Exception {
        long inventory = upload(FulfillmentWorkbookTest.inventory("存货库存表"));
        long picking = upload(FulfillmentWorkbookTest.picking());
        assertThat(request(get(DATASETS + "/periods")).path("items")).isEmpty();
        assertThat(request(get(DATASETS + "/{id}/mappings", inventory)).toString())
                .contains("opening_inventory", "closing_inventory", "CNY").doesNotContain("WAN_CNY", "FEN");
        assertThat(request(get(DATASETS + "/{id}/mappings", picking)).toString())
                .contains("picking_lines", "picking_error_lines", "NUMBER").doesNotContain("CNY");
        reject(post(DATASETS + "/versions/{id}/publish", picking));
        reject(submission("2026-10", 0, List.of(inventory), List.of()));
        assertThat(review().path("candidates")).hasSize(2);
        var release = publish(MONTH, 0, List.of(inventory, picking), List.of());
        var stock = source(release, "inventory");
        var picks = source(release, "picking");
        assertThat(stock.path("amount").decimalValue()).isEqualByComparingTo("39000");
        assertThat(stock.path("sheetName").asText()).isEqualTo("Stock");
        assertThat(picks.path("amount").decimalValue()).isEqualByComparingTo("790");
        assertThat(picks.path("rowCount").asLong()).isEqualTo(4);
        assertThat(period(MONTH).path("datasetVersionId")).isEqualTo(release.path("datasetVersionId"));
    }

    @Test
    void fulfillmentResultsReconcileStockAndAllPickingLinesOnTheSelectedMonthWithoutSales() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long inventory = upload(FulfillmentWorkbookTest.inventory("存货库存表"));
        long cost = upload(CostWorkbookTest.novemberCosts());
        long picking = upload(FulfillmentWorkbookTest.picking());
        long id = publish(MONTH, 0, List.of(inventory, cost, picking), List.of()).path("datasetVersionId").asLong();
        var days = execute("INVENTORY_TURNOVER_DAYS", id);
        assertThat(days.path("value").decimalValue()).isEqualByComparingTo("24.6");
        assertThat(days.path("unit").asText()).isEqualTo("DAY");
        var detail = request(get(BASE + "/pack-metrics/results/{id}", days.path("id").asLong()));
        assertThat(detail.path("datasetVersionId").asLong()).isEqualTo(id);
        assertThat(detail.at("/basis/rowCount").asInt()).isEqualTo(8);
        assertThat(detail.at("/basis/sourceVersionIds/inventory").asLong()).isEqualTo(inventory);
        assertThat(detail.at("/basis/source/sheetName").asText()).isEqualTo("Stock");
        assertThat(detail.at("/basis/sourceVersionIds/cost").asLong()).isEqualTo(cost);
        assertThat(detail.at("/basis/inputs/opening_inventory").decimalValue()).isEqualByComparingTo("36000");
        assertThat(detail.at("/basis/inputs/closing_inventory").decimalValue()).isEqualByComparingTo("42000");
        assertThat(detail.at("/basis/inputs/average_inventory").decimalValue()).isEqualByComparingTo("39000");
        assertThat(detail.at("/basis/inputs/month_days").asInt()).isEqualTo(30);
        assertThat(detail.at("/basis/inputs/metric(DIRECT_COST)").decimalValue()).isEqualByComparingTo("47552");
        var accuracy = execute("PICKING_ACCURACY", id);
        assertThat(accuracy.path("unit").asText()).isEqualTo("RATIO");
        assertThat(accuracy.path("value").decimalValue()).isEqualByComparingTo("0.991139");
        assertThat(accuracy.at("/basis/rowCount").asInt()).isEqualTo(4);
        assertThat(accuracy.at("/basis/sourceVersionIds/picking").asLong()).isEqualTo(picking);
        assertThat(accuracy.at("/basis/inputs/picking_lines").asInt()).isEqualTo(790);
        assertThat(accuracy.at("/basis/inputs/picking_error_lines").asInt()).isEqualTo(7);
        assertThat(accuracy.at("/basis/inputs").has("material_cost")).isFalse();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"2024-02,29,1809.6", "2025-02,28,1747.2", "2026-12,31,1934.4"})
    void inventoryUsesCalendarDaysFromTheReviewedMonthNotTheImportDate(String month, int days, String expected)
            throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long stock = upload(FulfillmentWorkbookTest.inventory("库存统计 " + month));
        long cost = upload(CostWorkbookTest.costs(month, 5));
        var release = publish(month, 0, List.of(cost, stock), List.of());
        var result = request(post(BASE + "/pack-metrics/INVENTORY_TURNOVER_DAYS/execute-auto")
                .param("packCode", "manufacturing").param("period", month));
        assertThat(result.path("datasetVersionId")).isEqualTo(release.path("datasetVersionId"));
        assertThat(result.at("/basis/inputs/month_days").asInt()).isEqualTo(days);
        assertThat(result.at("/basis/inputs/metric(DIRECT_COST)").decimalValue()).isEqualByComparingTo("625");
        assertThat(result.path("value").decimalValue()).isEqualByComparingTo(expected);
    }

    @Test
    void missingTablesZeroDenominatorsAndRealZeroRemainDistinctAfterCorrections() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        long stock = upload(FulfillmentWorkbookTest.inventory("存货库存表"));
        long pendingCost = upload(CostWorkbookTest.novemberCosts());
        long noErrors = upload(singleRow(new String[]{"周次", "拣货行数", "错误行数"}, "第5周", 45, 0));
        long original = publish(MONTH, 0, List.of(stock, noErrors), List.of()).path("datasetVersionId").asLong();
        var missingCost = execute("INVENTORY_TURNOVER_DAYS", original);
        assertThat(missingCost.path("status").asText()).isEqualTo("MISSING_INPUT");
        assertThat(missingCost.path("reason").asText()).isEqualTo("cost");
        assertThat(missingCost.path("value").isNull()).isTrue();
        assertThat(missingCost.at("/basis/inputs/average_inventory").decimalValue()).isEqualByComparingTo("39000");
        var perfect = execute("PICKING_ACCURACY", original);
        assertThat(perfect.path("status").asText()).isEqualTo("COMPUTED");
        assertThat(perfect.path("value").decimalValue()).isEqualByComparingTo("1");
        long zeroCost = upload(singleRow(new String[]{"产品编码", "材料成本", "人工成本", "制造费用"}, "P", 0, 0, 0));
        long noLines = upload(singleRow(new String[]{"周次", "拣货行数", "错误行数"}, "第1周", 0, 0));
        long replacement = publish(MONTH, original, List.of(zeroCost, noLines), List.of(stock))
                .path("datasetVersionId").asLong();
        for (String code : List.of("INVENTORY_TURNOVER_DAYS", "PICKING_ACCURACY")) {
            var zero = execute(code, replacement);
            assertThat(zero.path("status").asText()).isEqualTo("NOT_CALCULABLE");
            assertThat(zero.path("reason").asText()).isEqualTo("ZERO_DENOMINATOR");
            assertThat(zero.path("denominator").decimalValue()).isZero();
            assertThat(zero.path("value").isNull()).isTrue();
        }
        long errors = upload(singleRow(new String[]{"周次", "拣货行数", "错误行数"}, "第2周", 5, 5));
        long latest = publish(MONTH, replacement, List.of(pendingCost, errors), List.of())
                .path("datasetVersionId").asLong();
        var missing = execute("INVENTORY_TURNOVER_DAYS", latest);
        assertThat(missing.path("reason").asText()).isEqualTo("inventory");
        assertThat(missing.path("status").asText()).isEqualTo("MISSING_INPUT");
        assertThat(missing.path("value").isNull()).isTrue();
        var allWrong = execute("PICKING_ACCURACY", latest);
        assertThat(allWrong.path("status").asText()).isEqualTo("COMPUTED");
        assertThat(allWrong.path("value").decimalValue()).isZero();
        String resultPath = BASE + "/pack-metrics/results/" + perfect.path("id").asLong();
        var saved = request(get(resultPath));
        assertThat(saved.path("datasetVersionId").asLong()).isEqualTo(original);
        assertThat(saved.at("/basis/sourceVersionIds/picking").asLong()).isEqualTo(noErrors);
        assertThat(saved.path("value").decimalValue()).isEqualByComparingTo("1");
        api.perform(get(resultPath).header("Authorization", "Bearer other")).andExpect(status().isBadRequest());
        reject(post(BASE + "/pack-metrics/PICKING_ACCURACY/execute").param("packCode", "manufacturing")
                .param("datasetVersionId", Long.toString(errors)).param("period", MONTH));
    }

    private static MockMultipartFile singleRow(String[] headers, Object... values) throws Exception {
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
            var sheet = book.createSheet("Data");
            SalesWorkbookTest.row(sheet, 1, (Object[]) headers);
            SalesWorkbookTest.row(sheet, 2, values);
            return SalesWorkbookTest.file(book);
        }
    }

    @Test
    void financeAndFulfillmentShareOneReleaseButOnlyConsumeTheirOwnMeasures() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        assertThat(review().path("tableTypes")).extracting(JsonNode::asText)
                .contains("inventory", "picking", "expense", "after_sales", "cost", "sales");
        long inventory = upload(FulfillmentWorkbookTest.inventory("存货库存表"));
        long picking = upload(FulfillmentWorkbookTest.picking());
        long sales = upload(sales(71890, 2500));
        long cost = upload(CostWorkbookTest.novemberCosts());
        long expense = upload(ExpenseWorkbookTest.expenses(1800, 2671));
        long service = upload(ExpenseWorkbookTest.service(600));
        var release = publish(MONTH, 0, List.of(inventory, picking, sales, cost, expense, service), List.of());
        long id = release.path("datasetVersionId").asLong();
        assertThat(release.path("sources")).hasSize(6);
        var profit = execute("OPERATING_PROFIT", id);
        var turnover = execute("INVENTORY_TURNOVER_DAYS", id);
        var accuracy = execute("PICKING_ACCURACY", id);
        assertThat(profit.path("value").decimalValue()).isEqualByComparingTo("3684");
        assertThat(turnover.path("value").decimalValue()).isEqualByComparingTo("24.6");
        assertThat(accuracy.path("value").decimalValue()).isEqualByComparingTo("0.991139");
        assertThat(turnover.at("/basis/rowCount").asInt()).isEqualTo(8);
        assertThat(accuracy.at("/basis/rowCount").asInt()).isEqualTo(4);
        assertThat(profit.at("/basis/inputs").has("opening_inventory")).isFalse();
        assertThat(accuracy.at("/basis/inputs").has("after_sales_fee")).isFalse();
        for (var result : List.of(profit, turnover, accuracy)) {
            assertThat(result.path("datasetVersionId").asLong()).isEqualTo(id);
            assertThat(result.at("/basis/sourceVersionIds/inventory").asLong()).isEqualTo(inventory);
            assertThat(result.at("/basis/sourceVersionIds/picking").asLong()).isEqualTo(picking);
            assertThat(result.at("/basis/sourceVersionIds/expense").asLong()).isEqualTo(expense);
            assertThat(result.at("/basis/sourceVersionIds/after_sales").asLong()).isEqualTo(service);
        }
    }

    private JsonNode execute(String code, long version) throws Exception {
        return request(post(BASE + "/pack-metrics/{code}/execute", code).param("packCode", "manufacturing")
                .param("period", MONTH).param("datasetVersionId", Long.toString(version)));
    }

    private static MockMultipartFile sales(int gross, int refund) throws Exception {
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
            var sheet = book.createSheet("Orders");
            SalesWorkbookTest.row(sheet, 1, "订单号", "订单日期", "用户ID", "产品编码", "含税GMV（元）", "退款金额（元）", "支付状态");
            SalesWorkbookTest.row(sheet, 2, "Paid-1", "2026-11-01", "Buyer", "Part-6", gross, refund, "已支付");
            SalesWorkbookTest.row(sheet, 3, "Ignored", "2026-11-02", "Buyer", "Part-0", 99999, 0, "未支付");
            return SalesWorkbookTest.file(book);
        }
    }

    private long upload(MockMultipartFile file) throws Exception {
        var review = request(multipart(IMPORT + "/preview").file(file).param("period", MONTH)).path("sales");
        assertThat(review.path("issues")).isEmpty();
        var batch = request(multipart(IMPORT + "/batch")
                .file(new MockMultipartFile("files", file.getOriginalFilename(), file.getContentType(), file.getBytes()))
                .param("period", MONTH).param("salesMappings", json.writeValueAsString(List.of(review.path("mapping")))));
        String url = IMPORT + "/batches/" + batch.path("id").asLong();
        await().atMost(Duration.ofSeconds(15)).until(() -> request(get(url)).hasNonNull("finishedAt"));
        var result = request(get(url)).at("/files/0/results/0");
        assertThat(result.path("status").asText()).as(result.toString()).isEqualTo("SUCCEEDED");
        return result.path("datasetVersionId").longValue();
    }

    @Test
    void aTrendPointKeepsItsOctoberReleaseAndSourcesAfterCorrectionAndLeavesSeptemberBlank() throws Exception {
        activation.activate(tenant, "manufacturing", null, 1L, "reviewer");
        String october = "2026-10";
        long octoberSales = upload(SalesWorkbookTest.multiMonth(false));
        long novemberSales = review().at("/candidates/0/id").longValue();
        long octoberCost = upload(CostWorkbookTest.costs(october, 2));
        long novemberCost = upload(CostWorkbookTest.costs(MONTH, 5));
        long original = publish(october, 0, List.of(octoberSales, octoberCost), List.of())
                .path("datasetVersionId").longValue();
        long current = publish(MONTH, 0, List.of(novemberSales, novemberCost), List.of())
                .path("datasetVersionId").longValue();
        var prior = request(post(BASE + "/pack-metrics/GROSS_MARGIN/execute").param("packCode", "manufacturing")
                .param("period", october).param("datasetVersionId", Long.toString(original)));
        var checked = execute("GROSS_MARGIN", current);
        String series = BASE + "/pack-metrics/GROSS_MARGIN/series";
        String query = """
                {"packCode":"manufacturing","periods":["2026-09","2026-10","2026-11"],"resultId":%d}
                """.formatted(checked.path("id").longValue());
        var points = request(post(series).contentType(MediaType.APPLICATION_JSON).content(query)).path("points");
        assertThat(points).hasSize(3);
        assertThat(points.at("/0/period").asText()).isEqualTo("2026-09");
        assertThat(points.at("/0/resultId").isNull()).isTrue();
        assertThat(points.at("/0/value").isNull()).isTrue();
        assertThat(points.at("/1/period").asText()).isEqualTo(october);
        assertThat(points.at("/1/resultId")).isEqualTo(prior.path("id"));
        assertThat(points.at("/1/datasetVersionId").longValue()).isEqualTo(original);
        assertThat(points.at("/1/value").decimalValue()).isEqualByComparingTo("0.216301");
        assertThat(points.at("/2/resultId")).isEqualTo(checked.path("id"));
        assertThat(points.at("/2/datasetVersionId").longValue()).isEqualTo(current);
        assertThat(points.at("/2/value").decimalValue()).isEqualByComparingTo("-2.930818");
        reject(post(series).contentType(MediaType.APPLICATION_JSON).content(query.replace(MONTH, "2026-08")));

        long correction = upload(CostWorkbookTest.costs(october, 4));
        publish(october, original, List.of(correction), List.of(octoberSales));
        long clicked = points.at("/1/resultId").longValue();
        var detail = request(get(BASE + "/pack-metrics/results/{id}", clicked));
        assertThat(detail.path("period").asText()).isEqualTo(october);
        assertThat(detail.path("asOf").asText()).isEqualTo("2026-10-01");
        assertThat(detail.path("scopeType").asText()).isEqualTo("ALL");
        assertThat(detail.path("metricVersion")).isEqualTo(checked.path("metricVersion"));
        assertThat(detail.path("unit").asText()).isEqualTo("RATIO");
        assertThat(detail.path("datasetVersionId").longValue()).isEqualTo(original);
        assertThat(detail.path("numerator").decimalValue()).isEqualByComparingTo("69");
        assertThat(detail.path("denominator").decimalValue()).isEqualByComparingTo("319");
        assertThat(detail.at("/basis/sourceVersionIds/cost").longValue()).isEqualTo(octoberCost);
        assertThat(detail.at("/basis/sourceVersionIds/sales").longValue()).isEqualTo(octoberSales);
        String rows = BASE + "/pack-metrics/results/{id}/cost-rows";
        var originalRows = request(get(rows, clicked));
        assertThat(originalRows.path("costVersionId").longValue()).isEqualTo(octoberCost);
        assertThat(originalRows.path("rows")).hasSize(2);
        assertThat(originalRows.at("/rows/1/rowNo").intValue()).isEqualTo(5);
        api.perform(get(rows, clicked).header("Authorization", "Bearer reader")).andExpect(status().isForbidden());
    }

    @Test
    void metricFavoritesStayWithTheAuthenticatedUserAndTenant() throws Exception {
        String favorites = BASE + "/metric-favorites";
        String item = favorites + "/SALES_REVENUE";
        assertThat(request(post(item)).toString()).isEqualTo("[\"SALES_REVENUE\"]");
        assertThat(request(get(favorites).header("X-User-Id", 1), "peer")).isEmpty();
        assertThat(request(get(favorites).header("X-Tenant-Id", tenant), "other")).isEmpty();
        assertThat(request(post(item), "peer").toString()).isEqualTo("[\"SALES_REVENUE\"]");
        assertThat(request(delete(item))).isEmpty();
        assertThat(request(get(favorites))).isEmpty();
        assertThat(request(get(favorites), "peer").toString()).isEqualTo("[\"SALES_REVENUE\"]");
    }

    private JsonNode request(MockHttpServletRequestBuilder request) throws Exception {
        return request(request, "reviewer");
    }

    private JsonNode request(MockHttpServletRequestBuilder request, String actor) throws Exception {
        var response = api.perform(request.header("Authorization", "Bearer " + actor))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).path("data");
    }
}
