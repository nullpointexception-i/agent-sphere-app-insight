package com.buukle.agent.insight.it;

import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.datasource.service.ExcelImportService;
import com.buukle.agent.insight.module.datasource.service.ExcelPreviewService;
import com.buukle.agent.insight.pack.PackActivationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real import, authentication filter, database queue and HTML. Only the AS HTTP boundary is replaced. */
@SpringBootTest(properties = {"spring.ai.mcp.server.enabled=false", "insight.job.poll-interval-ms=100",
        "insight.security.order-detail-roles=ANALYST",
        "insight.security.cost-detail-roles=ANALYST,COST_REVIEWER",
        "insight.security.expense-detail-roles=ANALYST,EXPENSE_REVIEWER",
        "insight.as.outline.business-type=approved-outline", "insight.as.outline.retention-accepted=true",
        "insight.as.outline.timeout=2s",
        "insight.as.chapter.tenant-id=916", "insight.as.chapter.provider-code=approved",
        "insight.as.chapter.business-type=approved-chapter", "insight.as.chapter.identity-confirmed=true",
        "insight.as.chapter.retention-accepted=true", "insight.as.chapter.chapter-deadline=3s",
        "insight.as.chapter.poll-interval=200ms"})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "INSIGHT_IT", matches = "true")
@org.junit.jupiter.api.TestInstance(org.junit.jupiter.api.TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class MonthlyReportIT {
    private static final String REPORTS = "/api/v1/insight/reports";
    private static final String WRITER = "Bearer test-writer";
    private static final String SUGGEST = REPORTS + "/outline/suggest";
    private static final String ADJUST = "增加销售收入前五的商品，把订单价值改名为客单表现";
    private static final String PROPOSED = """
            {"sections":["ORDER_VALUE"],"sectionTitles":{"ORDER_VALUE":"客单表现"},
             "salesRankings":[{"metricCode":"SALES_REVENUE","dimension":"product_code","limit":5}]}
            """;
    private static final long TENANT = 916L;
    private static final String PACK = "manufacturing";
    private static final String MONTH = "2026-11";
    private static final String ANALYSIS = "[[netGmv]]分摊至[[paidOrders]]，核算出[[orderValue]]。同一支付订单的多条商品行不重复计单。";
    private static final String CHECK = "需核实退款是否已归入原支付订单所属业务月。";
    private static final String ADVICE = "建议复核支付订单的去重范围与退款归属。";
    private static HttpServer as;
    private static volatile JsonNode submission;
    private static volatile String fault;
    private static volatile String faultSection;
    private static volatile java.util.concurrent.CountDownLatch delayed;
    private static volatile java.util.concurrent.CountDownLatch sent;
    private static final java.util.concurrent.ExecutorService AS_POOL = java.util.concurrent.Executors.newCachedThreadPool();
    private static final java.util.concurrent.atomic.AtomicLong TASK_IDS = new java.util.concurrent.atomic.AtomicLong();
    private static final java.util.concurrent.ConcurrentHashMap<Long, TaskFixture> TASKS =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile int taskSubmissions;
    private static volatile int taskStops;

    /** One submitted AS task: the frozen input plus the fault state captured at submission time. */
    private static final class TaskFixture {
        private final JsonNode input;
        private final String fault;
        private final String faultSection;
        private volatile boolean stopped;

        private TaskFixture(JsonNode input, String fault, String faultSection) {
            this.input = input;
            this.fault = fault;
            this.faultSection = faultSection;
        }

        private String section() {
            return input.has("citations") ? input.path("section").asText()
                    : input.path("citation").path("section").asText();
        }

        private boolean late() {
            return "late".equals(fault) && (faultSection == null || faultSection.equals(section()));
        }
    }
    @Autowired private PackActivationService activation;
    @Autowired private ExcelPreviewService previews;
    @Autowired private ExcelImportService imports;
    @Autowired private DatasetService datasets;
    @Autowired private com.buukle.agent.insight.module.dataset.service.FieldMappingService mappings;
    @Autowired private ObjectMapper json;
    @Autowired private MockMvc api;
    private long versionId;
    private JsonNode aov;

    @DynamicPropertySource
    static void asEndpoint(DynamicPropertyRegistry properties) throws IOException {
        as = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        as.createContext("/api/v1/auth/introspect", exchange -> {
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            long tenant = "Bearer other-tenant".equals(auth) ? 917 : TENANT;
            String role = switch (auth) {
                case "Bearer reader" -> "VIEWER";
                case "Bearer cost-reviewer" -> "COST_REVIEWER";
                case "Bearer expense-reviewer" -> "EXPENSE_REVIEWER";
                default -> "ANALYST";
            };
            // Real AS opaque tokens (password login) carry no expiry: expiresAt is null. The chapter
            // submitter gate must accept that, mirroring AsAuthFilter (ticket 02 F2 regression guard).
            reply(exchange, """
                    {"active":true,"userId":7,"username":"writer","tenantId":%d,"tenantStatus":"ACTIVE",
                     "roles":["%s"],"expiresAt":null}
                    """.formatted(tenant, role));
        });
        as.createContext("/api/v1/sso/me", exchange -> reply(exchange, WRITER.equals(
                exchange.getRequestHeaders().getFirst("Authorization"))
                ? "{\"providerCode\":\"approved\",\"subject\":\"confirmed-subject\"}" : "{}"));
        as.createContext("/api/v1/api/completions", exchange -> {
            var codec = new ObjectMapper();
            submission = codec.readTree(exchange.getRequestBody());
            if ("idOnly".equals(fault)) {
                reply(exchange, "{\"id\":80,\"status\":\"COMPLETED\"}");
                return;
            }
            if ("late".equals(fault)) {
                try {
                    delayed.await(8, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            reply(exchange, codec.createObjectNode().put("content",
                    "valid".equals(fault) || "late".equals(fault) ? PROPOSED : fault).toString());
        });
        as.createContext("/api/v1/api/tasks", exchange -> {
            var codec = new ObjectMapper();
            String path = exchange.getRequestURI().getPath();
            if ("POST".equals(exchange.getRequestMethod()) && "/api/v1/api/tasks".equals(path)) {
                JsonNode body = codec.readTree(exchange.getRequestBody());
                if (!"approved".equals(body.path("code").asText())
                        || !"confirmed-subject".equals(body.path("subject").asText())
                        || !"approved-chapter".equals(body.path("businessType").asText())) {
                    replyStatus(exchange, 403, "{}");
                    return;
                }
                long id = TASK_IDS.incrementAndGet();
                JsonNode input = body.path("context").path("input");
                var merged = codec.createObjectNode();
                merged.put("code", body.path("code").asText());
                merged.put("subject", body.path("subject").asText());
                merged.put("businessType", body.path("businessType").asText());
                merged.put("taskTimeoutSeconds", body.path("taskTimeoutSeconds").asInt());
                merged.put("goal", body.path("goal").asText());
                merged.set("input", input);
                merged.set("config", body.path("config"));
                merged.set("expectedOutput", body.path("expectedOutput"));
                submission = merged;
                taskSubmissions++;
                TASKS.put(id, new TaskFixture(input, fault, faultSection));
                reply(exchange, codec.createObjectNode().put("id", id).put("status", "QUEUED").toString());
                return;
            }
            String rest = path.substring("/api/v1/api/tasks/".length());
            long id = Long.parseLong(rest.split("/")[0]);
            TaskFixture task = TASKS.get(id);
            var query = exchange.getRequestURI().getQuery();
            if (task == null || query == null || !query.contains("code=approved")
                    || !query.contains("subject=confirmed-subject") || !query.contains("businessType=approved-chapter")) {
                replyStatus(exchange, 403, "{}");
                return;
            }
            if (rest.endsWith("/stop")) {
                task.stopped = true;
                taskStops++;
                sent.countDown();
                reply(exchange, "{}");
                return;
            }
            var view = codec.createObjectNode().put("id", id);
            if (task.stopped) {
                view.put("status", "CANCELLED");
            } else if (task.late() && delayed.getCount() > 0) {
                view.put("status", "RUNNING");
            } else {
                view.put("status", "COMPLETED");
                String result = taskResult(task, codec);
                if (result != null) view.put("resultJson", result);
            }
            reply(exchange, view.toString());
        });
        as.setExecutor(AS_POOL);
        as.start();
        properties.add("insight.as.base-url", () -> "http://127.0.0.1:" + as.getAddress().getPort());
    }

    @AfterAll
    static void close() {
        if (as != null) as.stop(0);
        AS_POOL.shutdownNow();
    }

    private static void reply(HttpExchange exchange, String body) throws IOException {
        replyStatus(exchange, 200, body);
    }

    private static void replyStatus(HttpExchange exchange, int status, String body) throws IOException {
        try (exchange) {
            var bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", MediaType.APPLICATION_JSON_VALUE);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }

    /** Builds the chapter payload the fixture agent would return, applying the captured fault. */
    private static String taskResult(TaskFixture task, ObjectMapper codec) {
        JsonNode input = task.input;
        if ("idOnly".equals(task.fault)) return null;
        if (input.has("citations")) {
            var narrative = codec.createObjectNode();
            narrative.set("citations", input.path("citations").deepCopy());
            StringBuilder analysis = new StringBuilder("本期指标事实已核验。");
            for (JsonNode citation : input.path("citations")) {
                if ("COMPUTED".equals(citation.path("status").asText()) && citation.path("value").isTextual()) {
                    analysis.append("[[").append(citation.path("metricCode").asText()).append("]] ");
                }
            }
            narrative.put("analysis", analysis.toString().strip());
            narrative.put("verification", "需核实本期指标来源与口径。");
            narrative.put("recommendation", "建议复核本期指标事实。");
            if (task.faultSection != null && task.faultSection.equals(input.path("section").asText())) {
                if ("empty".equals(task.fault)) {
                    narrative.put("analysis", " ");
                } else if (!"late".equals(task.fault) && !"valid".equals(task.fault)) {
                    ((ObjectNode) narrative.path("citations").path(0)).put(task.fault, "incorrect");
                }
            }
            return narrative.toString();
        }
        var chapter = codec.createObjectNode().put("analysis", ANALYSIS).put("verification", CHECK)
                .put("recommendation", ADVICE);
        chapter.set("citation", input.path("citation").deepCopy());
        if (chapter.path("citation").isArray()) {
            boolean expenseOnly = "VARIABLE_COST".equals(chapter.at("/citation/0/metricCode").asText());
            chapter.put("analysis", expenseOnly ? "可变成本按费用科目归集。" : "产品成本归集材料、人工及制造费用。")
                    .put("verification", "需核实费用科目归属。")
                    .put("recommendation", "建议核对成本与费用明细。");
        }
        String currentSection = input.path("citation").path("section").asText();
        if (task.faultSection == null || task.faultSection.equals(currentSection)) {
            switch (task.fault) {
                case "empty" -> chapter.put("analysis", " ");
                case "script" -> chapter.put("verification", "需核实<script>alert('untrusted')</script>");
                case "wrongAmount" -> chapter.put("analysis", ANALYSIS + "客单价为９９９９元。");
                case "wrongUnit" -> chapter.put("analysis", ANALYSIS.replace("[[orderValue]]", "[[orderValue]]万元"));
                case "wrongPeriod" -> chapter.put("analysis", "去年同期" + ANALYSIS);
                case "swapped" -> chapter.put("analysis", "[[orderValue]]分摊至[[netGmv]]，支付订单共有[[paidOrders]]。");
                case "unitOverride" -> chapter.put("analysis", ANALYSIS + "客单价以美元计价。");
                case "unsupportedClaim" -> chapter.put("analysis", ANALYSIS + "营销力度使客单价翻番。");
                case "duplicateMarker" -> chapter.put("analysis", ANALYSIS + "客单价[[orderValue]]。");
                case "comparison" -> chapter.put("analysis", ANALYSIS + "客单价环比大幅增长。");
                case "cause" -> chapter.put("analysis", ANALYSIS + "促销活动导致客单价下降。");
                case "query" -> chapter.put("recommendation", "建议 SELECT * FROM orders");
                case "valid", "late" -> { }
                default -> ((ObjectNode) chapter.path("citation")).put(task.fault, "incorrect");
            }
        }
        return chapter.toString();
    }

    @BeforeEach
    void publishAndCalculate() throws Exception {
        submission = null;
        fault = "valid";
        faultSection = null;
        taskSubmissions = 0;
        taskStops = 0;
        TASKS.clear();
        delayed = new java.util.concurrent.CountDownLatch(1);
        sent = new java.util.concurrent.CountDownLatch(1);
        if (aov != null) return;
        activation.activate(TENANT, PACK, null, 7L, "writer");
        byte[] bytes = SalesResultsIT.workbook();
        var file = new MockMultipartFile("file", "sales.xlsx", "application/octet-stream", bytes);
        var mapping = previews.preview(file).sales().mapping();
        versionId = imports.importSales(bytes, "sales.xlsx", mapping, TENANT, 7L, "writer").version().datasetVersionId();
        datasets.publish(versionId, TENANT);
        aov = data(post("/api/v1/insight/pack-metrics/AOV/execute").header("Authorization", WRITER)
                .param("packCode", PACK).param("period", MONTH).param("datasetVersionId", String.valueOf(versionId)));
    }

    @Test
    void confirmedOrderValueIsGeneratedFromThePinnedPaymentFactsAndReopensAsTheSameHtml() throws Exception {
        var request = confirmed();
        JsonNode draft = generate(request);
        long id = draft.path("id").longValue();
        assertThat(id).isPositive();
        assertThat(draft.path("status").asText()).isEqualTo("GENERATING");
        var report = settled(id, "DRAFT");
        var snapshot = json.readTree(report.path("jsonBody").textValue());
        assertThat(snapshot.path("perspective").asText()).isEqualTo("SALES");
        assertThat(snapshot.path("sections").toString()).isEqualTo("[\"ORDER_VALUE\"]");
        assertThat(snapshot.path("chapter").path("status").asText()).isEqualTo("VERIFIED");
        assertThat(snapshot.path("metrics").size()).isOne();
        var metric = snapshot.path("metrics").get(0);
        assertThat(metric.path("resultId")).isEqualTo(aov.path("id"));
        assertThat(metric.path("code").asText()).isEqualTo("AOV");
        for (String field : new String[]{"metricVersion", "formulaSnapshot", "datasetVersionId", "asOf", "period",
                "scopeType", "basis", "unit"}) {
            assertThat(metric.path(field)).as(field).isEqualTo(aov.path(field));
        }
        for (String field : new String[]{"value", "numerator", "denominator"}) {
            assertThat(metric.path(field).decimalValue()).as(field).isEqualByComparingTo(aov.path(field).decimalValue());
        }
        assertThat(submission.path("code").asText()).isEqualTo("approved");
        assertThat(submission.path("subject").asText()).isEqualTo("confirmed-subject");
        assertThat(submission.path("businessType").asText()).isEqualTo("approved-chapter");
        assertThat(submission.path("taskTimeoutSeconds").asInt()).isEqualTo(600);
        assertThat(submission.path("goal").asText()).isNotBlank();
        assertThat(submission.path("expectedOutput").path("required").toString())
                .contains("analysis", "verification", "recommendation", "citation");
        assertThat(snapshot.path("subject").asText()).isEqualTo("confirmed-subject");
        assertThat(snapshot.path("chapter").path("taskId").asLong()).isPositive();
        assertThat(submission.path("input").toString()).doesNotContain("writer", "O10", "U10", "sales.xlsx", "order_no");
        assertThat(submission.path("input").path("instructions").asText())
                .contains("[[netGmv]]", "[[paidOrders]]", "[[orderValue]]").doesNotContain("{{");
        // Regression guard (ticket 02 F1): AS renders only goal/config/expectedOutput into the model
        // prompt and never renders context, so the model-facing contract must travel via config.
        var configSections = submission.path("config").path("sections");
        assertThat(configSections.size()).isEqualTo(2);
        assertThat(configSections.get(0).path("body").asText())
                .isEqualTo(submission.path("input").path("instructions").asText());
        assertThat(configSections.get(1).path("body").asText())
                .isEqualTo(submission.path("input").path("citation").toString());
        var citation = submission.path("input").path("citation");
        assertThat(citation.path("resultId").asText()).isEqualTo(aov.path("id").asText());
        assertThat(citation.path("datasetVersionId").asText()).isEqualTo(String.valueOf(versionId));
        assertThat(citation.path("asOf").asText()).isEqualTo("2026-11-01");
        assertThat(citation.path("scope").asText()).isEqualTo("ALL");
        assertThat(citation.path("numerator").asText()).isEqualTo("69390");
        assertThat(citation.path("denominator").asText()).isEqualTo("10");
        assertThat(citation.path("value").asText()).isEqualTo("6939");
        assertThat(citation.path("unit").asText()).isEqualTo("CNY/ORDER");
        String html = html(id);
        assertThat(html).contains("2026-11-01", "#" + aov.path("id").asText(), "69,390 元", "10 单", "6,939 元/单",
                "同一支付订单的多条商品行不重复计单", CHECK, ADVICE, "企业口径", "订单价值")
                .doesNotContain("<script", "[[", "O10", "U10", "sales.xlsx", "confirmed-subject", "test-writer");
        assertThat(html(id)).isEqualTo(html);
    }

    @Test
    void oneTimeSignatureOnPublishedOrderValueDoesNotChangeHistoryOrReview() throws Exception {
        long id = generate(confirmed()).path("id").asLong();
        settled(id, "DRAFT");
        assertThat(html(id)).contains("月报草稿");
        for (String state : new String[]{"REVIEWED", "PUBLISHED"}) {
            api.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
                            REPORTS + "/{id}/review", id).header("Authorization", WRITER)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + state + "\"}"))
                    .andExpect(status().isOk());
        }
        var detail = get(REPORTS + "/{id}", id).header("Authorization", WRITER);
        var before = data(detail);
        String saved = html(id);
        assertThat(saved).contains("月报正式版", "6,939 元/单", "2026-11").doesNotContain("草稿", "汇报人");
        String signed = api.perform(get(REPORTS + "/{id}/html", id).header("Authorization", WRITER)
                        .param("reporter", "  A & <Owner>  "))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(signed).contains("汇报人：A &amp; &lt;Owner&gt;").doesNotContain("<Owner>");
        assertThat(signed.replaceFirst("<footer.*?</footer>", "")).isEqualTo(saved);
        assertThat(html(id)).isEqualTo(saved);
        assertThat(data(detail)).isEqualTo(before);
    }

    @ParameterizedTest
    @CsvSource({"idOnly,AS_EMPTY_BODY", "empty,AS_EMPTY_BODY", "resultId,AS_INVALID_CITATION",
            "period,AS_INVALID_CITATION", "asOf,AS_INVALID_CITATION", "datasetVersionId,AS_INVALID_CITATION",
            "scope,AS_INVALID_CITATION", "value,AS_INVALID_CITATION", "unit,AS_INVALID_CITATION",
            "numerator,AS_INVALID_CITATION", "denominator,AS_INVALID_CITATION", "metricVersion,AS_INVALID_CITATION",
            "script,AS_INVALID_BODY", "query,AS_INVALID_BODY", "wrongAmount,AS_INVALID_BODY", "wrongUnit,AS_INVALID_BODY",
            "swapped,AS_INVALID_BODY", "unitOverride,AS_INVALID_BODY", "duplicateMarker,AS_INVALID_BODY",
            "unsupportedClaim,AS_INVALID_BODY", "wrongPeriod,AS_INVALID_BODY", "comparison,AS_INVALID_BODY",
            "cause,AS_INVALID_BODY", "late,AS_TIMEOUT"})
    void anUnverifiedChapterRemainsAFailedDraftWithTraceableReason(String variation, String reason) throws Exception {
        fault = variation;
        var draft = generate(confirmed());
        long id = draft.path("id").longValue();
        var jobId = json.readTree(draft.path("jsonBody").textValue()).path("jobId").longValue();
        assertThat(jobId).isPositive();
        await().atMost(Duration.ofSeconds(6)).untilAsserted(() -> {
            var job = data(get("/api/v1/insight/jobs/{id}", jobId).header("Authorization", WRITER));
            assertThat(job.path("status").asText()).isIn("SUCCEEDED", "FAILED");
        });
        if (variation.equals("late")) {
            delayed.countDown();
            assertThat(sent.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        }
        var job = data(get("/api/v1/insight/jobs/{id}", jobId).header("Authorization", WRITER));
        assertThat(job.path("status").asText()).isEqualTo("FAILED");
        assertThat(job.path("errorMessage").asText()).isEqualTo(reason);
        var report = settled(id, "FAILED");
        var chapter = json.readTree(report.path("jsonBody").textValue()).path("chapter");
        assertThat(chapter.path("status").asText()).isEqualTo("FAILED");
        assertThat(chapter.path("error").asText()).isEqualTo(reason);
        assertThat(report.path("reviewStatus").asText()).isEqualTo("DRAFT");
        assertThat(html(id)).contains(reason, "草稿", "6,939 元/单").doesNotContain("<script", "untrusted", CHECK, ADVICE);
        for (String state : new String[]{"REVIEWED", "PUBLISHED"}) {
            api.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(REPORTS + "/{id}/review", id)
                            .header("Authorization", WRITER).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"" + state + "\"}"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void retriesOnlyTheFailedChapterAndKeepsTheVerifiedSnapshot() throws Exception {
        var sku = data(post("/api/v1/insight/pack-metrics/SKU_AVG_CONTRIBUTION/execute")
                .header("Authorization", WRITER).param("packCode", PACK).param("period", MONTH)
                .param("datasetVersionId", String.valueOf(versionId)));
        var request = confirmed();
        request.set("sections", json.createArrayNode().add("ORDER_VALUE").add("PRODUCT_CONTRIBUTION"));
        request.set("metricResultIds", json.createArrayNode().add(aov.path("id")).add(sku.path("id")));
        fault = "resultId";
        faultSection = "PRODUCT_CONTRIBUTION";

        long id = generate(request).path("id").asLong();
        var failed = settled(id, "FAILED");
        var failedSnapshot = json.readTree(failed.path("jsonBody").asText());
        assertThat(failedSnapshot.at("/chapters/0/status").asText()).isEqualTo("VERIFIED");
        assertThat(failedSnapshot.at("/chapters/1/status").asText()).isEqualTo("FAILED");
        String verifiedAnalysis = failedSnapshot.at("/chapters/0/analysis").asText();
        JsonNode verifiedBasis = failedSnapshot.at("/metrics/0").deepCopy();

        fault = "valid";
        faultSection = null;
        var retried = data(post(REPORTS + "/{id}/retry", id).header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sections\":[\"PRODUCT_CONTRIBUTION\"]}"));
        assertThat(retried.path("id").asLong()).isEqualTo(id);
        assertThat(retried.path("status").asText()).isEqualTo("GENERATING");
        for (String reviewStatus : new String[]{"REVIEWED", "PUBLISHED"}) {
            api.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
                            REPORTS + "/{id}/review", id).header("Authorization", WRITER)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"" + reviewStatus + "\"}"))
                    .andExpect(status().isBadRequest());
        }

        var completed = settled(id, "DRAFT");
        var completedSnapshot = json.readTree(completed.path("jsonBody").asText());
        assertThat(completedSnapshot.at("/chapters/0/status").asText()).isEqualTo("VERIFIED");
        assertThat(completedSnapshot.at("/chapters/0/analysis").asText()).isEqualTo(verifiedAnalysis);
        assertThat(completedSnapshot.at("/metrics/0")).isEqualTo(verifiedBasis);
        assertThat(completedSnapshot.at("/chapters/1/status").asText()).isEqualTo("VERIFIED");
        var readiness = data(get(REPORTS + "/{id}/review", id).header("Authorization", WRITER));
        assertThat(readiness.path("canSubmitReview").asBoolean()).isTrue();
        api.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
                        REPORTS + "/{id}/review", id).header("Authorization", WRITER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"REVIEWED\"}"))
                .andExpect(status().isOk());
        var publishReady = data(get(REPORTS + "/{id}/review", id).header("Authorization", WRITER));
        assertThat(publishReady.path("canPublish").asBoolean()).isTrue();
        api.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
                        REPORTS + "/{id}/review", id).header("Authorization", WRITER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PUBLISHED\"}"))
                .andExpect(status().isOk());
        api.perform(post(REPORTS + "/{id}/retry", id).header("Authorization", WRITER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sections\":[\"PRODUCT_CONTRIBUTION\"]}"))
                .andExpect(status().isBadRequest());
        api.perform(post(REPORTS + "/{id}/retry", id).header("Authorization", WRITER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sections\":[\"ORDER_VALUE\"]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void retryRejectsVerifiedChaptersWithoutCreatingAnotherJobOrReport() throws Exception {
        long id = generate(confirmed()).path("id").asLong();
        settled(id, "DRAFT");
        var before = data(get(REPORTS).header("Authorization", WRITER));
        api.perform(post(REPORTS + "/{id}/retry", id).header("Authorization", WRITER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sections\":[\"ORDER_VALUE\"]}"))
                .andExpect(status().isBadRequest());
        assertThat(data(get(REPORTS).header("Authorization", WRITER))).isEqualTo(before);
    }
    @Test
    void noBypassThroughTheLegacyBuilderAndNoGenerationWithoutTheAuthorizedCurrentFact() throws Exception {
        var request = confirmed();
        request.put("tenantId", TENANT).put("subject", "confirmed-subject");
        String path = REPORTS + "/generate";
        for (String token : new String[]{"Bearer reader", "Bearer unbound"}) {
            api.perform(post(path).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                    .content(request.toString())).andExpect(status().isForbidden());
        }
        api.perform(post(path).header("Authorization", "Bearer other-tenant").contentType(MediaType.APPLICATION_JSON)
                .content(request.toString())).andExpect(status().is4xxClientError());
        var wrongResult = data(post("/api/v1/insight/pack-metrics/REFUND_RATE/execute").header("Authorization", WRITER)
                .param("packCode", PACK).param("period", MONTH).param("datasetVersionId", String.valueOf(versionId)));
        for (ObjectNode invalid : new ObjectNode[]{request.deepCopy().put("period", "2026-10"),
                request.deepCopy().put("perspective", "MANUFACTURING"), request.deepCopy().put("scope", "DEPT"),
                request.deepCopy().put("datasetVersionId", versionId + 100), request.deepCopy().put("packCode", "unbound"),
                request.deepCopy().set("sections", json.createArrayNode()),
                request.deepCopy().set("metricResultIds", json.createArrayNode()),
                request.deepCopy().set("metricResultIds", json.createArrayNode().add(wrongResult.path("id"))),
                request.deepCopy().set("metricResultIds", json.createArrayNode().add(-42))}) {
            api.perform(post(path).header("Authorization", WRITER).contentType(MediaType.APPLICATION_JSON)
                    .content(invalid.toString())).andExpect(status().isBadRequest());
        }
        assertThat(submission).isNull();
        var multi = request.deepCopy().put("requestId", UUID.randomUUID().toString());
        multi.set("sections", json.createArrayNode().add("ORDER_VALUE").add("PRODUCT_CONTRIBUTION"));
        var multiDraft = generate(multi);
        assertThat(multiDraft.path("status").asText()).isEqualTo("GENERATING");
        var multiSaved = settled(multiDraft.path("id").asLong(), "DRAFT");
        var multiSnapshot = json.readTree(multiSaved.path("jsonBody").asText());
        assertThat(multiSnapshot.at("/chapters/0/status").asText()).isEqualTo("VERIFIED");
        assertThat(multiSnapshot.at("/chapters/1/status").asText()).isEqualTo("MISSING_INPUT");
        assertThat(html(multiDraft.path("id").asLong())).contains("月报草稿", "数据缺口", "SKU_AVG_CONTRIBUTION")
                .doesNotContain("月报正式版");

        api.perform(post(REPORTS).header("Authorization", WRITER).contentType(MediaType.APPLICATION_JSON)
                .content(request.toString())).andExpect(status().isBadRequest());
        api.perform(post("/api/v1/insight/jobs").header("Authorization", WRITER).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"MONTHLY_REPORT\",\"reportId\":51}")).andExpect(status().isBadRequest());
        assertThat(submission.path("businessType").asText()).isEqualTo("approved-chapter");
    }

    @Test
    void duplicateConfirmationAndPreviewDuringGenerationDoNotCreateOrPublishASecondReport() throws Exception {
        var request = confirmed();
        request.putObject("sectionTitles").put("ORDER_VALUE", "复核订单价值");
        fault = "late";
        var draft = generate(request);
        long id = draft.path("id").longValue();
        try {
            await().atMost(Duration.ofSeconds(1)).untilAsserted(() -> {
                var progress = data(get(REPORTS + "/{id}", id).header("Authorization", WRITER));
                assertThat(json.readTree(progress.path("jsonBody").asText())
                        .at("/chapters/0/status").asText()).isEqualTo("PROCESSING");
            });
            assertThat(generate(request).path("id").longValue()).isEqualTo(id);
            api.perform(get(REPORTS + "/{id}/html", id).header("Authorization", WRITER)).andExpect(status().isBadRequest());
            api.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(REPORTS + "/{id}/review", id)
                            .header("Authorization", WRITER).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"PUBLISHED\"}"))
                    .andExpect(status().isBadRequest());
        } finally {
            delayed.countDown();
        }
        settled(id, "DRAFT");
        assertThat(html(id)).contains("<h1>复核订单价值</h1>");
        assertThat(generate(request).path("id").longValue()).isEqualTo(id);
        // The SSO subject is an identity reference persisted for resume; the bearer token never is.
        assertThat(generate(request).path("jsonBody").textValue()).doesNotContain("test-writer")
                .contains("confirmed-subject");
        var otherTenant = "Bearer other-tenant";
        for (String suffix : new String[]{"", "/html"}) {
            api.perform(get(REPORTS + "/{id}" + suffix, id).header("Authorization", otherTenant))
                    .andExpect(status().isBadRequest());
        }
        api.perform(get("/api/v1/insight/pack-metrics/results/{id}", aov.path("id").longValue())
                .header("Authorization", otherTenant)).andExpect(status().isBadRequest());
        api.perform(get(REPORTS + "/{id}/html", id)).andExpect(status().isUnauthorized());
    }

    @Test
    void missingRefundInputCannotProduceAChapterOrReplaceTheOriginalSnapshot() throws Exception {
        var request = confirmed();
        var id = generate(request).path("id").longValue();
        settled(id, "DRAFT");
        var saved = html(id);
        byte[] bytes = SalesResultsIT.workbook();
        var file = new MockMultipartFile("file", "new.xlsx", "application/octet-stream", bytes);
        var mapping = previews.preview(file).sales().mapping();
        long corrected = imports.importSales(bytes, "new.xlsx", mapping, TENANT, 7L, "writer").version().datasetVersionId();
        mappings.replace(corrected, TENANT, mappings.list(corrected, TENANT).stream()
                .filter(field -> !field.semanticField().equals("refund_amount")).toList());
        datasets.publish(corrected, TENANT);
        var missing = data(post("/api/v1/insight/pack-metrics/AOV/execute").header("Authorization", WRITER)
                .param("packCode", PACK).param("period", MONTH).param("datasetVersionId", String.valueOf(corrected)));
        assertThat(missing.path("status").asText()).isEqualTo("MISSING_INPUT");
        submission = null;
        request.put("datasetVersionId", corrected).put("requestId", UUID.randomUUID().toString());
        for (JsonNode result : new JsonNode[]{aov, missing}) {
            request.putArray("metricResultIds").add(result.path("id"));
            api.perform(post(REPORTS + "/generate").header("Authorization", WRITER)
                    .contentType(MediaType.APPLICATION_JSON).content(request.toString())).andExpect(status().isBadRequest());
        }
        assertThat(submission).isNull();
        assertThat(html(id)).isEqualTo(saved);
    }

    @Test
    void cancellationPreventsALateChapterFromReplacingTheFailedDraft() throws Exception {
        fault = "late";
        var draft = generate(confirmed());
        long id = draft.path("id").longValue();
        long jobId = json.readTree(draft.path("jsonBody").textValue()).path("jobId").longValue();
        await().atMost(Duration.ofSeconds(3)).until(() -> submission != null);
        var cancelled = data(post("/api/v1/insight/jobs/{id}/cancel", jobId).header("Authorization", WRITER));
        assertThat(cancelled.path("status").asText()).isEqualTo("CANCELLED");
        delayed.countDown();
        assertThat(sent.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        var report = settled(id, "FAILED");
        assertThat(report.path("jsonBody").textValue()).contains("CHAPTER_CANCELLED").doesNotContain(ADVICE);
        assertThat(html(id)).contains("CHAPTER_CANCELLED").doesNotContain(ADVICE);
        assertThat(taskStops).isPositive();
    }

    private ObjectNode suggestion() {
        var body = json.createObjectNode().put("period", MONTH).put("datasetVersionId", versionId)
                .put("perspective", "SALES").put("instruction", ADJUST);
        var current = body.putObject("current");
        current.putArray("sections").add("ORDER_VALUE");
        current.putObject("sectionTitles");
        current.putArray("salesRankings");
        return body;
    }

    @Test
    void outlineSuggestionPreviewsTitleAndRankingWithoutChangingTheTemplateOrReportHistory() throws Exception {
        String templates = "/api/v1/insight/report-templates";
        var template = data(post(templates).header("Authorization", WRITER).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Orders","perspective":"SALES","scope":"ALL","sections":["ORDER_VALUE"]}
                        """));
        var draft = confirmed().put("templateId", template.path("id").asLong()).put("templateVersion", 1);
        long id = generate(draft).path("id").asLong();
        settled(id, "DRAFT");
        String original = html(id);
        var history = data(get(REPORTS).header("Authorization", WRITER));
        var request = suggestion().put("templateId", template.path("id").asLong()).put("templateVersion", 1);
        var preview = data(post(SUGGEST).header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(request.toString()));

        assertThat(preview.path("period").asText()).isEqualTo(MONTH);
        assertThat(preview.path("datasetVersionId").asLong()).isEqualTo(versionId);
        assertThat(preview.path("templateId")).isEqualTo(template.path("id"));
        assertThat(preview.path("templateVersion").asInt()).isOne();
        assertThat(preview.path("perspective").asText()).isEqualTo("SALES");
        assertThat(preview.path("before")).isEqualTo(request.path("current"));
        assertThat(preview.path("after")).isEqualTo(json.readTree(PROPOSED));
        assertThat(submission.path("businessType").asText()).isEqualTo("approved-outline");
        assertThat(submission.path("subject").asText()).isEqualTo("confirmed-subject");
        var input = submission.path("input");
        assertThat(input.path("instruction").asText()).isEqualTo(ADJUST);
        assertThat(input.path("current")).isEqualTo(request.path("current"));
        assertThat(input.path("catalog").path("ORDER_VALUE").asText()).isEqualTo("订单价值");
        assertThat(input.path("dimensions").toString()).isEqualTo("[\"product_code\",\"sales_channel\"]");
        assertThat(input.toString()).doesNotContain("writer", "O10", "U10", "sales.xlsx", "order_no", "6939", "metricResultIds");
        assertTemplateUnchanged(data(get(templates + "/{id}", template.path("id").asLong())
                .header("Authorization", WRITER)), template);
        assertThat(data(get(REPORTS).header("Authorization", WRITER))).isEqualTo(history);
        assertThat(html(id)).isEqualTo(original);

        var edited = draft.deepCopy().put("requestId", UUID.randomUUID().toString());
        edited.setAll((ObjectNode) preview.path("after"));
        data(post(REPORTS + "/outline/confirm").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(edited.toString()));
        var nextId = generate(edited).path("id").asLong();
        var next = json.readTree(settled(nextId, "DRAFT").path("jsonBody").asText());
        assertThat(next.at("/template/sectionTitles/ORDER_VALUE").asText()).isEqualTo("客单表现");
        assertThat(next.at("/salesRankings/0/rule")).isEqualTo(preview.at("/after/salesRankings/0"));
        assertThat(html(nextId)).contains("<h1>客单表现</h1>", "商品", "营业收入");
        assertThat(html(id)).isEqualTo(original);
        var versions = data(get(templates + "/{id}/versions", template.path("id").asLong())
                .header("Authorization", WRITER));
        assertThat(versions).hasSize(1);
        assertTemplateUnchanged(versions.get(0), template);
    }

    /**
     * The suggestion must not change the template. PostgreSQL rounds timestamps to microseconds while
     * the POST response keeps Java's nanoseconds, so createdAt is compared within that rounding error
     * instead of by string equality; every other field must match exactly.
     */
    private void assertTemplateUnchanged(JsonNode actual, JsonNode expected) {
        var actualCopy = actual.deepCopy();
        var expectedCopy = expected.deepCopy();
        var actualCreated = ((ObjectNode) actualCopy).remove("createdAt");
        var expectedCreated = ((ObjectNode) expectedCopy).remove("createdAt");
        assertThat(actualCopy).isEqualTo(expectedCopy);
        var drift = Duration.between(java.time.LocalDateTime.parse(expectedCreated.asText()),
                java.time.LocalDateTime.parse(actualCreated.asText())).abs();
        assertThat(drift).isLessThanOrEqualTo(Duration.ofNanos(500));
    }

    @Test
    void outlineSuggestionRejectsUnrecognisedContentAndOutOfCatalogChangesAsAWhole() throws Exception {
        String rule = "{\"metricCode\":\"SALES_REVENUE\",\"dimension\":\"product_code\",\"limit\":5}";
        var request = suggestion();
        for (String invalid : new String[]{"{}", "null", "not a suggestion", request.path("current").toString(),
                PROPOSED + " {}", PROPOSED.replace("\"sections\":", "\"sections\":[],\"sections\":"),
                PROPOSED.replace("\"sections\":", "\"formula\":\"gmv * 3\",\"sections\":"),
                PROPOSED.replace("\"sections\":", "\"period\":\"2026-01\",\"sections\":"),
                PROPOSED.replace("[\"ORDER_VALUE\"]", "[]").replace("{\"ORDER_VALUE\":\"客单表现\"}", "{}"),
                PROPOSED.replace("[\"ORDER_VALUE\"]", "[\"ORDER_VALUE\",\"ORDER_VALUE\"]"),
                PROPOSED.replace("ORDER_VALUE", "COST_OVERVIEW"), PROPOSED.replace("ORDER_VALUE", "NEW_CHAPTER"),
                PROPOSED.replace("\"ORDER_VALUE\":", "\"SALES_REVIEW\":"),
                PROPOSED.replace("客单表现", "  "), PROPOSED.replace("客单表现", "<script>"),
                PROPOSED.replace("客单表现", "=gross_gmv*2"), PROPOSED.replace("客单表现", "a".repeat(121)),
                PROPOSED.replace("\"客单表现\"", "123"), PROPOSED.replace("\"客单表现\"", "null"),
                PROPOSED.replace("SALES_REVENUE", "NEW_METRIC"), PROPOSED.replace("product_code", "user_id"),
                PROPOSED.replace(rule, rule + "," + rule), PROPOSED.replace("\"limit\":5", "\"limit\":5,\"formula\":\"x\""),
                PROPOSED.replace(":5", ":1.5"), PROPOSED.replace(":5", ":21"), PROPOSED.replace(":5", ":0")}) {
            assertSuggestionFailure(request, invalid, "AS_INVALID_BODY");
        }
        assertSuggestionFailure(request, "idOnly", "AS_EMPTY_BODY");
        assertSuggestionFailure(request, " ", "AS_EMPTY_BODY");
        try {
            assertSuggestionFailure(request, "late", "AS_TIMEOUT");
        } finally {
            delayed.countDown();
        }
        assertThat(confirmed().path("sections").toString()).isEqualTo("[\"ORDER_VALUE\"]");
    }

    private void assertSuggestionFailure(ObjectNode request, String response, String reason) throws Exception {
        fault = response;
        var result = api.perform(post(SUGGEST).header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(request.toString())).andReturn().getResponse();
        assertThat(result.getStatus()).as(response).isEqualTo(503);
        var error = json.readTree(result.getContentAsByteArray());
        assertThat(error.path("message").asText()).isEqualTo(reason);
        assertThat(error.path("data").isNull()).isTrue();
    }

    @Test
    void outlineSuggestionRequiresWriteAccessAnAuthorizedIdentityAndAnExactTemplateAndMonth() throws Exception {
        var request = suggestion().put("tenantId", TENANT).put("subject", "confirmed-subject");
        api.perform(post(SUGGEST).contentType(MediaType.APPLICATION_JSON).content(request.toString()))
                .andExpect(status().isUnauthorized());
        for (String auth : new String[]{"Bearer reader", "Bearer unknown-sso"}) {
            api.perform(post(SUGGEST).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                    .content(request.toString())).andExpect(status().isForbidden());
        }
        api.perform(post(SUGGEST).header("Authorization", "Bearer other-tenant").header("X-Tenant-Id", TENANT)
                .contentType(MediaType.APPLICATION_JSON).content(request.toString())).andExpect(status().is4xxClientError());
        var template = data(post("/api/v1/insight/report-templates").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Cost review","perspective":"MANUFACTURING","sections":["COST_OVERVIEW"]}
                        """));
        var mismatch = request.deepCopy().put("templateId", template.path("id").asLong()).put("templateVersion", 1);
        var stale = mismatch.deepCopy().put("perspective", "MANUFACTURING").put("templateVersion", 2);
        stale.withObject("/current").putArray("sections").add("COST_OVERVIEW");
        for (var invalid : new ObjectNode[]{mismatch, stale, request.deepCopy().put("templateVersion", 2),
                request.deepCopy().put("period", "2026-10"), request.deepCopy().put("instruction", "  "),
                request.deepCopy().put("datasetVersionId", 0), request.deepCopy().put("perspective", "MANUFACTURING")}) {
            api.perform(post(SUGGEST).header("Authorization", WRITER).contentType(MediaType.APPLICATION_JSON)
                    .content(invalid.toString())).andExpect(status().isBadRequest());
        }
        assertThat(submission).isNull();
    }

    @Test
    void outlineSuggestionCanStartFromAClearedDraftAndEditNonSalesChaptersWithoutOfferingRankings() throws Exception {
        var request = suggestion().put("perspective", "MANUFACTURING").put("instruction", "增加成本总览和成本与毛利");
        request.withObject("/current").putArray("sections");
        fault = """
                {"sections":["COST_AND_MARGIN","COST_OVERVIEW"],"sectionTitles":{},"salesRankings":[]}
                """;
        var preview = data(post(SUGGEST).header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(request.toString()));
        assertThat(preview.path("before").path("sections")).isEmpty();
        assertThat(preview.path("after")).isEqualTo(json.readTree(fault));
        assertThat(submission.at("/input/catalog")).hasSize(5);
        assertThat(submission.at("/input/dimensions")).isEmpty();
        assertThat(submission.at("/input/metrics")).isEmpty();
        assertSuggestionFailure(request, PROPOSED.replace("ORDER_VALUE", "COST_OVERVIEW"), "AS_INVALID_BODY");
    }

    @Test
    void onlyCompleteDimensionsCanBeConfirmedForThisSalesMonth() throws Exception {
        String options = REPORTS + "/rankings/options";
        assertThat(data(get(options).header("Authorization", WRITER).param("period", MONTH)
                .param("datasetVersionId", String.valueOf(versionId))).toString())
                .isEqualTo("[\"product_code\",\"sales_channel\"]");
        var request = confirmed();
        var choice = request.putArray("salesRankings").addObject().put("metricCode", "REFUND_RATE")
                .put("dimension", "sales_channel").put("limit", 5);
        var preview = data(post(REPORTS + "/outline/confirm").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(request.toString()));
        assertThat(preview.path("period").asText()).isEqualTo(MONTH);
        assertThat(preview.path("salesRankings")).isEqualTo(request.path("salesRankings"));

        byte[] bytes = SalesResultsIT.workbook();
        var file = new MockMultipartFile("file", "missing.xlsx", "application/octet-stream", bytes);
        var mapping = previews.preview(file).sales().mapping();
        long missing = imports.importSales(bytes, "missing.xlsx", mapping, TENANT, 7L, "writer").version().datasetVersionId();
        mappings.replace(missing, TENANT, mappings.list(missing, TENANT).stream()
                .filter(field -> !field.semanticField().equals("product_code")).toList());
        datasets.publish(missing, TENANT);
        assertThat(data(get(options).header("Authorization", WRITER).param("period", MONTH)
                .param("datasetVersionId", String.valueOf(missing))).toString()).isEqualTo("[\"sales_channel\"]");
        request.put("datasetVersionId", missing);
        assertSuggestionFailure(suggestion().put("datasetVersionId", missing), PROPOSED, "AS_INVALID_BODY");
        assertThat(submission.at("/input/dimensions").toString()).isEqualTo("[\"sales_channel\"]");
        for (var invalid : new ObjectNode[]{choice.deepCopy().put("dimension", "product_code"),
                choice.deepCopy().put("metricCode", "AOV"), choice.deepCopy().put("dimension", "user_id"),
                choice.deepCopy().put("limit", 0), choice.deepCopy().put("limit", 21)}) {
            request.putArray("salesRankings").add(invalid);
            api.perform(post(REPORTS + "/outline/confirm").header("Authorization", WRITER)
                    .contentType(MediaType.APPLICATION_JSON).content(request.toString())).andExpect(status().isBadRequest());
        }
        api.perform(get(options).header("Authorization", WRITER).param("period", "2026-10")
                .param("datasetVersionId", String.valueOf(versionId))).andExpect(status().isBadRequest());
    }

    @Test
    void generatedSalesRankingsUseTheGroupFormulaAndOnlyAggregatesReachTheSavedReport() throws Exception {
        var release = publishSales("2026-09", 0, false);
        var request = rankedOutline(release);
        var id = generate(request).path("id").asLong();
        var report = settled(id, "DRAFT");
        var body = json.readTree(report.path("jsonBody").asText());
        var rankings = body.path("salesRankings");
        assertThat(rankings).hasSize(4);
        for (int i = 0; i < 4; i++) {
            assertThat(rankings.get(i).path("rule")).isEqualTo(request.path("salesRankings").get(i));
            assertThat(rankings.get(i).path("salesVersionId")).isEqualTo(release.at("/sources/0/id"));
        }
        var channels = rankings.at("/0/groups");
        assertThat(channels).hasSize(3);
        assertThat(channels.at("/0/key").asText()).isEqualTo("West");
        assertThat(channels.at("/1/key").asText()).isEqualTo("North");
        assertThat(channels.at("/1/value").decimalValue()).isEqualByComparingTo("0.01");
        assertThat(channels.at("/1/grossGmv").decimalValue()).isEqualByComparingTo("1000");
        assertThat(channels.at("/1/refundAmount").decimalValue()).isEqualByComparingTo("10");
        assertThat(channels.at("/2/status").asText()).isEqualTo("NOT_CALCULABLE");
        assertThat(channels.at("/2/value").isNull()).isTrue();
        assertThat(rankings.at("/1/groups")).hasSize(1);
        assertThat(rankings.at("/1/groups/0/key").asText()).isEqualTo("North");
        assertThat(rankings.at("/1/groups/0/value").decimalValue()).isEqualByComparingTo("876");
        assertThat(rankings.at("/2/groups/0/key").asText()).isEqualTo("P-1");
        assertThat(rankings.at("/2/groups/0/value").decimalValue()).isEqualByComparingTo("0.046012");
        assertThat(rankings.at("/3/groups/0/value").decimalValue()).isEqualByComparingTo("796");
        assertThat(rankings.at("/3/groups/1/value").decimalValue()).isEqualByComparingTo("275");
        assertThat(submission.path("input").toString()).doesNotContain("North", "PRIVATE-", "P-1");
        assertThat(body.toString()).doesNotContain("PRIVATE-", "orderNo", "buyer-");
        assertThat(html(id)).contains("2026-09", "North", "West", "P-1", "1.00%", "876 元", "不可计算",
                "营业收入", "退款率", "商品", "销售渠道").doesNotContain("PRIVATE-", "buyer-", "test-writer", "<script");
        assertThat(generate(request).path("id").asLong()).isEqualTo(id);
        request.putArray("salesRankings");
        api.perform(post(REPORTS + "/generate").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(request.toString())).andExpect(status().isBadRequest());
    }

    @Test
    void orderDrilldownRequiresCurrentDetailRightsAndStaysOnTheReportsOriginalRelease() throws Exception {
        var release = publishSales("2026-07", 0, false);
        var selection = rankedOutline(release);
        long id = generate(selection).path("id").asLong();
        var saved = settled(id, "DRAFT");
        String original = html(id);
        String path = REPORTS + "/{id}/rankings/{ranking}/groups/{group}/orders";
        var north = data(get(path, id, 1, 2).header("Authorization", WRITER));
        assertThat(north.path("period").asText()).isEqualTo("2026-07");
        assertThat(north.path("datasetVersionId")).isEqualTo(release.path("datasetVersionId"));
        assertThat(north.path("salesVersionId")).isEqualTo(release.at("/sources/0/id"));
        assertThat(north.path("salesVersionId")).isNotEqualTo(north.path("datasetVersionId"));
        assertThat(north.path("key").asText()).isEqualTo("North");
        assertThat(north.path("orders")).hasSize(2);
        assertThat(north.at("/orders/0/orderNo").asText()).isEqualTo("PRIVATE-A");
        assertThat(north.at("/orders/0/rowNo").asInt()).isEqualTo(2);
        assertThat(north.at("/orders/0/grossGmv").decimalValue()).isEqualByComparingTo("100");
        assertThat(north.at("/orders/0/refundAmount").decimalValue()).isEqualByComparingTo("10");
        assertThat(north.at("/orders/1/orderNo").asText()).isEqualTo("PRIVATE-B");
        assertThat(north.at("/orders/1/grossGmv").decimalValue()).isEqualByComparingTo("900");
        assertThat(north.at("/orders/1/refundAmount").decimalValue()).isEqualByComparingTo("0");
        assertThat(north.toString()).doesNotContain("buyer-", "PRIVATE-C", "PRIVATE-out");
        var sku = data(get(path, id, 3, 1).header("Authorization", WRITER));
        assertThat(sku.path("key").asText()).isEqualTo("P-1");
        assertThat(sku.path("orders")).hasSize(2);
        assertThat(sku.at("/orders/1/rowNo").asInt()).isEqualTo(5);
        assertThat(sku.at("/orders/1/orderNo").asText()).isEqualTo("PRIVATE-C");
        assertThat(sku.at("/orders/1/grossGmv").decimalValue()).isEqualByComparingTo("226");

        publishSales("2026-08", 0, true);
        var next = publishSales("2026-07", release.path("datasetVersionId").asLong(), true);
        assertThat(next.path("datasetVersionId")).isNotEqualTo(release.path("datasetVersionId"));
        api.perform(post(REPORTS + "/generate").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(selection.toString())).andExpect(status().isBadRequest());
        var revisedId = generate(rankedOutline(next)).path("id").asLong();
        settled(revisedId, "DRAFT");
        assertThat(html(revisedId)).contains("30.00%").doesNotContain("PRIVATE-new", "1.00%");
        assertThat(data(get(path, revisedId, 1, 1).header("Authorization", WRITER)).at("/orders/0/orderNo").asText())
                .isEqualTo("PRIVATE-new");
        assertThat(html(id)).isEqualTo(original);
        assertThat(data(get(path, id, 1, 2).header("Authorization", WRITER).param("period", "2026-08")
                .param("datasetVersionId", next.path("datasetVersionId").asText()).param("key", "West"))).isEqualTo(north);
        assertThat(data(get(REPORTS + "/{id}", id).header("Authorization", "Bearer reader")).path("jsonBody"))
                .isEqualTo(saved.path("jsonBody"));
        api.perform(get(path, id, 1, 2).header("Authorization", "Bearer reader").header("X-Tenant-Id", TENANT))
                .andExpect(status().isForbidden());
        api.perform(get(path, id, 1, 2)).andExpect(status().isUnauthorized());
        api.perform(get(path, id, 1, 2).header("Authorization", "Bearer other-tenant").header("X-Tenant-Id", TENANT))
                .andExpect(status().is4xxClientError());
        for (int[] out : new int[][]{{1, 4}, {2, 2}, {0, 1}, {5, 1}, {1, 0}}) {
            api.perform(get(path, id, out[0], out[1]).header("Authorization", WRITER)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void manufacturingRankingsReconcileWithTheFrozenLedgersAndEnforceCurrentRights() throws Exception {
        String period = "2026-06";
        long cost = costSource(period, 10000);
        long expense = uploadLedger(period, "expenses", new Object[][]{
                {"费用科目", "科目类型", "费用金额（元）"}, {"平台扣费", "可变", 1500}, {"推广投流费", "可变", 2500},
                {"包装费", "可变", 500}, {"物流费", "可变", 2000}, {"售后费用", "可变", 100},
                {"售后费用", "可变", 500}, {"销售费用", "可变", 400}, {"小计", "可变", 7500},
                {"管理费用", "管理", 2671}, {"研发费用", "研发", 400}, {"合计", "", 10571}});
        long service = uploadLedger(period, "support", new Object[][]{
                {"工单编号", "售后类型", "售后费用（元）"}, {"PRIVATE-ticket-A", "维修", 150}, {"PRIVATE-ticket-B", "维修", 200},
                {"PRIVATE-ticket-C", "维修", 0}, {"PRIVATE-ticket-D", "维修", 180}, {"PRIVATE-ticket-E", "维修", 70}});
        long release = publishLedgers(period, 0, cost, expense, service);
        var body = rankingOutline(period, release);
        body.putArray("expenseRankings").addObject().put("dimension", "expense_category")
                .put("metricCode", "VARIABLE_COST").put("limit", 20);
        var confirmed = (ObjectNode) data(post(REPORTS + "/outline/confirm").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(body.toString()));
        assertThat(confirmed.path("scope").asText()).isEqualTo("ALL");
        confirmed.put("packCode", PACK).put("requestId", UUID.randomUUID().toString());
        var ids = confirmed.putArray("metricResultIds");
        for (String code : new String[]{"DIRECT_COST", "VARIABLE_COST"}) {
            var fact = data(post("/api/v1/insight/pack-metrics/{code}/execute", code).header("Authorization", WRITER)
                    .param("packCode", PACK).param("period", period).param("datasetVersionId", Long.toString(release)));
            ids.add(fact.path("id"));
        }
        long id = generate(confirmed).path("id").asLong();
        var snapshot = json.readTree(settled(id, "DRAFT").path("jsonBody").asText());
        assertThat(snapshot.at("/metrics/0/resultId")).isEqualTo(ids.get(0));
        assertThat(snapshot.at("/metrics/1/resultId")).isEqualTo(ids.get(1));
        assertThat(snapshot.at("/metrics/0/value").decimalValue()).isEqualByComparingTo("47552");
        assertThat(snapshot.at("/metrics/1/value").decimalValue()).isEqualByComparingTo("7500");
        assertThat(snapshot.at("/costRankings/0/costVersionId").asLong()).isEqualTo(cost);
        assertThat(snapshot.at("/expenseRankings/0/expenseVersionId").asLong()).isEqualTo(expense);
        var products = snapshot.at("/costRankings/0/groups");
        assertThat(products).hasSize(7);
        assertThat(products.at("/0/key").asText()).isEqualTo("Part-A");
        assertThat(products.at("/0/rowCount").asInt()).isEqualTo(2);
        assertThat(products.at("/0/materialCost").decimalValue()).isEqualByComparingTo("12850");
        assertThat(products.at("/0/laborCost").decimalValue()).isEqualByComparingTo("1470");
        assertThat(products.at("/0/manufacturingOverhead").decimalValue()).isEqualByComparingTo("4039");
        assertThat(products).extracting(group -> group.path("value").asInt())
                .containsExactly(18359, 11483, 10139, 3719, 3299, 359, 194);
        var accounts = snapshot.at("/expenseRankings/0/groups");
        assertThat(accounts).extracting(group -> group.path("key").asText()).containsExactly("promotion_fee",
                "logistics_fee", "platform_fee", "after_sales_expense", "packaging_fee", "selling_expense");
        assertThat(accounts).extracting(group -> group.path("value").asInt()).containsExactly(2500, 2000, 1500, 600, 500, 400);
        assertThat(submission.path("input").toString()).doesNotContain("Part-A", "PRIVATE-ticket", "管理费用");
        String original = html(id);
        assertThat(original).contains("47552", "7500", "Part-A", "18359", "11483", "企业口径", "产品", "费用科目",
                        "材料成本", "人工成本", "制造费用", "售后", "月度数据版本 #" + release)
                .doesNotContain("客单价", "PRIVATE-ticket", "管理费用", "研发费用", "rowNo", "serviceNo", "<script");
        publishLedgers("2026-05", 0, costSource("2026-05", 1));
        long corrected = publishLedgers(period, release, costSource(period, 20000));
        assertThat(corrected).isNotEqualTo(release);
        assertThat(html(id)).isEqualTo(original);
        assertLedgerDetails(id, period, release, cost, expense);
    }

    private void assertLedgerDetails(long id, String period, long release, long cost, long expense) throws Exception {
        String rows = REPORTS + "/{id}/rankings/1/groups/{group}/rows";
        var product = data(get(rows, id, 1).param("kind", "cost").param("period", "2026-05").param("key", "Part-B")
                .header("Authorization", "Bearer cost-reviewer"));
        assertThat(product.path("period").asText()).isEqualTo(period);
        assertThat(product.path("datasetVersionId").asLong()).isEqualTo(release);
        assertThat(product.path("costVersionId").asLong()).isEqualTo(cost);
        assertThat(product.path("rows")).extracting(row -> row.path("productCode").asText()).containsExactly("Part-A", "Part-A");
        assertThat(product.at("/rows/0/materialCost").decimalValue()).isEqualByComparingTo("10000");
        var result = api.perform(get(rows, id, 4).param("kind", "expense").header("Authorization", "Bearer expense-reviewer"))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(result.getHeader("Cache-Control")).contains("no-store");
        var account = json.readTree(result.getContentAsByteArray()).path("data");
        assertThat(account.path("datasetVersionId").asLong()).isEqualTo(release);
        assertThat(account.path("expenseVersionId").asLong()).isEqualTo(expense);
        assertThat(account.path("key").asText()).isEqualTo("after_sales_expense");
        assertThat(account.path("rows")).extracting(row -> row.path("rowNo").asInt()).containsExactly(6, 7);
        assertThat(account.path("rows")).extracting(row -> row.path("amount").asInt()).containsExactly(100, 500);
        assertThat(account.toString()).doesNotContain("PRIVATE-ticket");
        for (String kind : new String[]{"cost", "expense"}) {
            String other = kind.equals("cost") ? "Bearer expense-reviewer" : "Bearer cost-reviewer";
            api.perform(get(rows, id, 1).param("kind", kind)).andExpect(status().isUnauthorized());
            for (String actor : new String[]{"Bearer reader", other}) {
                api.perform(get(rows, id, 1).param("kind", kind).header("Authorization", actor)).andExpect(status().isForbidden());
            }
            api.perform(get(rows, id, 1).param("kind", kind).header("Authorization", "Bearer other-tenant")
                    .header("X-Tenant-Id", TENANT)).andExpect(status().is4xxClientError());
            api.perform(get(rows, id, 8).param("kind", kind).header("Authorization", WRITER)).andExpect(status().isBadRequest());
            api.perform(get(rows, id, 1).param("kind", kind).param("size", "101").header("Authorization", WRITER))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void costRulesAreTheSameForManualSelectionTemplatesAndVerifiedSuggestions() throws Exception {
        String period = "2026-04";
        long version = publishLedgers(period, 0, costSource(period, 10000));
        var manual = rankingOutline(period, version);
        var rules = manual.path("costRankings");
        String options = REPORTS + "/rankings/options";
        assertThat(data(get(options).header("Authorization", WRITER).param("kind", "cost")
                .param("period", period).param("datasetVersionId", Long.toString(version))).toString())
                .isEqualTo("[\"product_code\"]");
        assertThat(data(get(options).header("Authorization", WRITER).param("kind", "expense")
                .param("period", period).param("datasetVersionId", Long.toString(version)))).isEmpty();
        var suggestion = suggestion().put("period", period).put("datasetVersionId", version)
                .put("perspective", "MANUFACTURING").put("instruction", "Show product cost rankings");
        suggestion.withObject("/current").set("sections", manual.path("sections"));
        var proposal = suggestion.withObject("/current").deepCopy();
        proposal.set("costRankings", rules);
        fault = proposal.toString();
        var preview = data(post(SUGGEST).header("Authorization", WRITER).contentType(MediaType.APPLICATION_JSON)
                .content(suggestion.toString()));
        assertThat(preview.path("after")).isEqualTo(proposal);
        assertThat(submission.at("/input/metrics").toString()).isEqualTo("[\"DIRECT_COST\"]");
        assertThat(submission.at("/input/instructions").asText()).contains("costRankings", "expenseRankings");
        String confirm = REPORTS + "/outline/confirm";
        assertThat(data(post(confirm).header("Authorization", WRITER).contentType(MediaType.APPLICATION_JSON)
                .content(manual.toString())).path("costRankings")).isEqualTo(rules);
        String templates = "/api/v1/insight/report-templates";
        var template = json.createObjectNode().put("name", "Cost ranking").put("perspective", "MANUFACTURING");
        template.set("sections", manual.path("sections"));
        template.putObject("displayParams").set("costRankings", rules);
        var created = data(post(templates).header("Authorization", WRITER).contentType(MediaType.APPLICATION_JSON)
                .content(template.toString()));
        assertThat(created.path("displayParams")).isEqualTo(template.path("displayParams"));
        var overLimit = proposal.deepCopy();
        overLimit.withObject("/costRankings/0").put("limit", 21);
        var mismatch = proposal.deepCopy();
        mismatch.withObject("/costRankings/0").put("dimension", "expense_category");
        var missing = proposal.deepCopy();
        missing.putArray("expenseRankings").addObject().put("metricCode", "VARIABLE_COST")
                .put("dimension", "expense_category").put("limit", 1);
        for (var invalid : new ObjectNode[]{overLimit, mismatch, missing}) {
            var request = manual.deepCopy().setAll(invalid);
            api.perform(post(confirm).header("Authorization", WRITER).contentType(MediaType.APPLICATION_JSON)
                    .content(request.toString())).andExpect(status().isBadRequest());
            assertSuggestionFailure(suggestion, invalid.toString(), "AS_INVALID_BODY");
        }
        long missingProduct = costSource("2026-03", 10000);
        mappings.replace(missingProduct, TENANT, mappings.list(missingProduct, TENANT).stream()
                .filter(field -> !"product_code".equals(field.semanticField())).toList());
        var selection = json.createObjectNode().put("period", "2026-03").put("baseVersionId", 0);
        selection.putArray("ids").add(missingProduct);
        selection.putArray("carryIds");
        api.perform(post("/api/v1/insight/datasets/monthly-releases").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(selection.toString())).andExpect(status().isBadRequest());
        // A sales product field cannot stand in for a reviewed cost product field.
        assertThat(data(get(options).header("Authorization", WRITER).param("kind", "cost")
                .param("period", MONTH).param("datasetVersionId", Long.toString(versionId)))).isEmpty();
        api.perform(post(confirm).header("Authorization", WRITER).contentType(MediaType.APPLICATION_JSON)
                .content(rankingOutline(MONTH, versionId).toString())).andExpect(status().isBadRequest());
    }

    @Test
    void enterpriseExpenseRankingRequiresAllAccountsAndLimitsVisibleGroupsNotThePinnedTotal() throws Exception {
        String period = "2026-02";
        String options = REPORTS + "/rankings/options";
        var rows = new Object[][]{{"费用科目", "科目类型", "金额（元）"}, {"平台扣费", "可变", 300},
                {"推广投流", "可变", 200}, {"包装", "可变", 40}, {"物流", "可变", 80},
                {"销售费用", "可变", 100}, {"售后", "可变", 0}};
        long incomplete = publishLedgers(period, 0, uploadLedger(period, "expenses", java.util.Arrays.copyOf(rows, 6)));
        var request = json.createObjectNode().put("period", period).put("datasetVersionId", incomplete)
                .put("perspective", "ENTERPRISE");
        request.putArray("sections").add("PROFIT_BREAKDOWN");
        request.putArray("expenseRankings").addObject().put("metricCode", "VARIABLE_COST")
                .put("dimension", "expense_category").put("limit", 1);
        assertThat(data(get(options).header("Authorization", WRITER).param("kind", "expense")
                .param("period", period).param("datasetVersionId", Long.toString(incomplete)))).isEmpty();
        api.perform(post(REPORTS + "/outline/confirm").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(request.toString())).andExpect(status().isBadRequest());
        long complete = publishLedgers(period, incomplete, uploadLedger(period, "expenses", rows));
        request.put("datasetVersionId", complete);
        var template = json.createObjectNode().put("name", "Expense ranking").put("perspective", "ENTERPRISE");
        template.set("sections", request.path("sections"));
        template.putObject("displayParams").set("expenseRankings", request.path("expenseRankings"));
        var saved = data(post("/api/v1/insight/report-templates").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(template.toString()));
        var confirmed = (ObjectNode) data(post(REPORTS + "/outline/confirm").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(request.toString()));
        var fact = data(post("/api/v1/insight/pack-metrics/VARIABLE_COST/execute").header("Authorization", WRITER)
                .param("packCode", PACK).param("period", period).param("datasetVersionId", Long.toString(complete)));
        confirmed.put("packCode", PACK).put("requestId", UUID.randomUUID().toString())
                .put("templateId", saved.path("id").asLong()).put("templateVersion", 1);
        confirmed.putArray("metricResultIds").add(fact.path("id"));
        long id = generate(confirmed).path("id").asLong();
        var snapshot = json.readTree(settled(id, "DRAFT").path("jsonBody").asText());
        assertThat(snapshot.at("/template/displayParams")).isEqualTo(template.path("displayParams"));
        assertThat(snapshot.at("/metrics/0/value").decimalValue()).isEqualByComparingTo("720");
        assertThat(snapshot.at("/expenseRankings/0/groups")).hasSize(1);
        assertThat(snapshot.at("/expenseRankings/0/groups/0/value").decimalValue()).isEqualByComparingTo("300");
        assertThat(snapshot.path("costRankings")).isEmpty();
        api.perform(get(REPORTS + "/{id}/rankings/1/groups/2/expense-rows", id).header("Authorization", WRITER))
                .andExpect(status().isBadRequest());
    }

    private ObjectNode rankingOutline(String period, long release) {
        var body = json.createObjectNode().put("period", period).put("datasetVersionId", release)
                .put("perspective", "MANUFACTURING");
        body.putArray("sections").add("COST_COMPONENTS");
        body.putArray("costRankings").addObject().put("dimension", "product_code").put("metricCode", "DIRECT_COST").put("limit", 20);
        return body;
    }

    private long costSource(String period, int material) throws Exception {
        // The seven reviewed products, with the largest split across two non-adjacent rows.
        return uploadLedger(period, "cost", new Object[][]{
                {"产品编码", "材料成本（元）", "人工成本（元）", "制造费用（元）"},
                {"Part-A", material, 1000, 3000}, {"Part-B", 8050, 920, 2513}, {"Part-A", 2850, 470, 1039},
                {"Part-C", 7100, 810, 2229}, {"Part-D", 2600, 300, 819}, {"Part-E", 250, 30, 79},
                {"Part-F", 2310, 264, 725}, {"Part-G", 136, 16, 42}, {"合计", 33296, 3810, 10446}});
    }

    private long uploadLedger(String period, String name, Object[][] rows) throws Exception {
        String path = "/api/v1/insight/datasets/import";
        byte[] bytes;
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(); var out = new java.io.ByteArrayOutputStream()) {
            var sheet = book.createSheet(name);
            for (int i = 0; i < rows.length; i++) SalesResultsIT.row(sheet, i + 1, rows[i]);
            book.write(out);
            bytes = out.toByteArray();
        }
        var file = new MockMultipartFile("file", name + ".xlsx", "application/octet-stream", bytes);
        var review = data(multipart(path + "/preview").file(file).param("period", period).header("Authorization", WRITER)).path("sales");
        assertThat(review.path("issues")).as(review.toString()).isEmpty();
        var batch = data(multipart(path + "/batch").file(new MockMultipartFile("files", file.getOriginalFilename(),
                file.getContentType(), bytes)).param("period", period).param("salesMappings", "[" + review.path("mapping") + "]")
                .header("Authorization", WRITER));
        var progress = get(path + "/batches/{id}", batch.path("id").asLong()).header("Authorization", WRITER);
        await().atMost(Duration.ofSeconds(10)).until(() -> data(progress).hasNonNull("finishedAt"));
        var result = data(progress).at("/files/0/results/0");
        assertThat(result.path("status").asText()).as(result.toString()).isEqualTo("SUCCEEDED");
        return result.path("datasetVersionId").asLong();
    }

    private long publishLedgers(String period, long base, long... sources) throws Exception {
        var selection = json.createObjectNode().put("period", period).put("baseVersionId", base);
        selection.set("ids", json.valueToTree(sources));
        selection.putArray("carryIds");
        return data(post("/api/v1/insight/datasets/monthly-releases").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(selection.toString())).path("datasetVersionId").asLong();
    }

    private ObjectNode rankedOutline(JsonNode release) throws Exception {
        String period = release.path("period").asText();
        long version = release.path("datasetVersionId").asLong();
        var fact = data(post("/api/v1/insight/pack-metrics/AOV/execute").header("Authorization", WRITER)
                .param("packCode", PACK).param("period", period).param("datasetVersionId", String.valueOf(version)));
        var body = json.createObjectNode().put("period", period).put("datasetVersionId", version).put("perspective", "SALES");
        body.putArray("sections").add("ORDER_VALUE");
        var rankings = body.putArray("salesRankings");
        for (var dimension : new String[]{"sales_channel", "product_code"}) {
            rankings.addObject().put("dimension", dimension).put("metricCode", "REFUND_RATE").put("limit", 5);
            rankings.addObject().put("dimension", dimension).put("metricCode", "SALES_REVENUE")
                    .put("limit", dimension.equals("sales_channel") ? 1 : 5);
        }
        var confirmed = (ObjectNode) data(post(REPORTS + "/outline/confirm").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(body.toString()));
        assertThat(confirmed.path("salesRankings")).isEqualTo(rankings);
        confirmed.put("packCode", PACK).put("requestId", UUID.randomUUID().toString());
        confirmed.putArray("metricResultIds").add(fact.path("id"));
        return confirmed;
    }

    private JsonNode publishSales(String period, long base, boolean replacement) throws Exception {
        byte[] bytes;
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(); var out = new java.io.ByteArrayOutputStream()) {
            var sheet = book.createSheet("Sales");
            SalesResultsIT.row(sheet, 1, "订单号", "业务日期", "用户ID", "产品编码", "渠道", "含税GMV（元）", "退款金额（元）", "支付状态");
            if (replacement) {
                SalesResultsIT.row(sheet, 2, "PRIVATE-new", period + "-09", "buyer-Z", "P-1", "North", 300, 90, "已支付");
            } else {
                SalesResultsIT.row(sheet, 2, "PRIVATE-A", period + "-01", "buyer-A", "P-1", "North", 100, 10, "已支付");
                SalesResultsIT.row(sheet, 3, "PRIVATE-B", period + "-02", "buyer-B", "P-2", "North", 900, 0, "已支付");
                SalesResultsIT.row(sheet, 4, "PRIVATE-out", period + "-03", "buyer-C", "P-1", "North", 9000, 0, "未支付");
                SalesResultsIT.row(sheet, 5, "PRIVATE-C", period + "-04", "buyer-D", "P-1", "West", 226, 5, "已支付");
                SalesResultsIT.row(sheet, 6, "PRIVATE-D", period + "-05", "buyer-E", "P-3", "Other", 0, 0, "已支付");
            }
            book.write(out);
            bytes = out.toByteArray();
        }
        String path = "/api/v1/insight/datasets";
        var file = new MockMultipartFile("file", "sales.xlsx", "application/octet-stream", bytes);
        var mapping = data(multipart(path + "/import/preview").file(file).header("Authorization", WRITER)).at("/sales/mapping");
        var batch = data(multipart(path + "/import/batch").file(new MockMultipartFile("files", "sales.xlsx",
                file.getContentType(), bytes)).param("period", period).param("salesMappings", "[" + mapping + "]")
                .header("Authorization", WRITER));
        var batchRequest = get(path + "/import/batches/{id}", batch.path("id").asLong()).header("Authorization", WRITER);
        await().atMost(Duration.ofSeconds(10)).until(() -> data(batchRequest).hasNonNull("finishedAt"));
        var source = data(batchRequest).at("/files/0/results/0/datasetVersionId");
        assertThat(source.asLong()).isPositive();
        var selection = json.createObjectNode().put("period", period).put("baseVersionId", base);
        selection.putArray("ids").add(source);
        selection.putArray("carryIds");
        return data(post(path + "/monthly-releases").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(selection.toString()));
    }

    @Test
    void sevenSourceReleaseGeneratesAllThreeConfirmedPerspectiveChapterCounts() throws Exception {
        String MONTH = "2026-12";
        MonthlyFacts facts = publishSevenSourceMonth(MONTH, 2500);
        long release = facts.release();
        var resultIds = facts.resultIds();

        String[][] perspectiveSections = {
                {"ENTERPRISE", "OPERATIONS_OVERVIEW", "PROFIT_BREAKDOWN", "BUDGET_ATTAINMENT", "ORDERS_AND_USERS",
                        "INVENTORY_AND_FULFILLMENT", "KEY_CHANGES"},
                {"SALES", "REVENUE_AND_BUDGET", "ORDER_VALUE", "REFUNDS_AND_REPURCHASE", "PRODUCT_CONTRIBUTION", "SALES_REVIEW"},
                {"MANUFACTURING", "COST_OVERVIEW", "COST_COMPONENTS", "COST_AND_MARGIN", "INVENTORY_AND_PICKING", "EXCEPTION_REVIEW"}
        };
        for (String[] perspective : perspectiveSections) {
            var outlineRequest = json.createObjectNode().put("period", MONTH).put("datasetVersionId", release)
                    .put("perspective", perspective[0]);
            var sections = outlineRequest.putArray("sections");
            for (int i = 1; i < perspective.length; i++) sections.add(perspective[i]);
            var outline = (ObjectNode) data(post(REPORTS + "/outline/confirm").header("Authorization", WRITER)
                    .contentType(MediaType.APPLICATION_JSON).content(outlineRequest.toString()));
            outline.put("packCode", PACK).put("requestId", UUID.randomUUID().toString());
            outline.set("metricResultIds", resultIds.deepCopy());
            long id = generate(outline).path("id").asLong();
            var saved = settled(id, "DRAFT");
            var snapshot = json.readTree(saved.path("jsonBody").asText());
            assertThat(snapshot.path("perspective").asText()).isEqualTo(perspective[0]);
            assertThat(snapshot.path("sections").size()).isEqualTo(perspective.length - 1);
            assertThat(snapshot.path("chapters").size()).isEqualTo(perspective.length - 1);
            assertThat(snapshot.path("metrics").size()).isEqualTo(facts.resultIds().size());
            for (int i = 0; i < perspective.length - 1; i++) {
                assertThat(snapshot.at("/sections/" + i).asText()).isEqualTo(perspective[i + 1]);
                assertThat(snapshot.at("/chapters/" + i + "/status").asText()).isEqualTo("VERIFIED");
            }
            for (JsonNode metric : snapshot.path("metrics")) {
                assertThat(metric.path("datasetVersionId").asLong()).isEqualTo(release);
            }
            assertThat(html(id)).contains(perspective[1], perspective[perspective.length - 1], "需核实", "建议")
                    .doesNotContain("[[");
        }
    }

    @Test
    @Order(1000)
    void freezesPriorYearAgoAndFormalBenchmarkComparisonsAcrossARevision() throws Exception {
        JsonNode yearRelease = publishSales("2098-01", 0, false);
        data(post("/api/v1/insight/pack-metrics/AOV/execute").header("Authorization", WRITER)
                .param("packCode", PACK).param("period", "2098-01")
                .param("datasetVersionId", yearRelease.path("datasetVersionId").asText()));
        JsonNode previousRelease = publishSales("2098-12", 0, false);
        data(post("/api/v1/insight/pack-metrics/AOV/execute").header("Authorization", WRITER)
                .param("packCode", PACK).param("period", "2098-12")
                .param("datasetVersionId", previousRelease.path("datasetVersionId").asText()));
        JsonNode currentRelease = publishSales("2099-01", 0, false);
        long currentVersion = currentRelease.path("datasetVersionId").asLong();
        JsonNode currentAov = data(post("/api/v1/insight/pack-metrics/AOV/execute").header("Authorization", WRITER)
                .param("packCode", PACK).param("period", "2099-01")
                .param("datasetVersionId", String.valueOf(currentVersion)));
        data(post("/api/v1/insight/metric-benchmarks").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"metricCode":"AOV","scopeType":"ALL","benchmarkType":"INTERNAL",
                         "name":"Approved order value standard","value":7000,"source":"approved-register",
                         "startPeriod":"2099-01","endPeriod":"2099-01"}
                        """));
        ObjectNode outline = json.createObjectNode().put("period", "2099-01")
                .put("datasetVersionId", currentVersion).put("perspective", "SALES");
        outline.putArray("sections").add("ORDER_VALUE");
        ObjectNode confirmed = (ObjectNode) data(post(REPORTS + "/outline/confirm").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(outline.toString()));
        confirmed.put("packCode", PACK).put("requestId", UUID.randomUUID().toString());
        confirmed.putArray("metricResultIds").add(currentAov.path("id").asLong());
        long reportId = generate(confirmed).path("id").asLong();
        JsonNode snapshot = json.readTree(settled(reportId, "DRAFT").path("jsonBody").asText());
        JsonNode comparison = snapshot.at("/metrics/0/comparison");
        assertThat(comparison.at("/previous/period").asText()).isEqualTo("2098-12");
        assertThat(comparison.at("/yearAgo/period").asText()).isEqualTo("2098-01");
        assertThat(comparison.at("/previous/resultId").asLong()).isPositive();
        assertThat(comparison.at("/yearAgo/resultId").asLong()).isPositive();
        assertThat(comparison.at("/benchmark/value").decimalValue()).isEqualByComparingTo("7000");
        assertThat(comparison.at("/benchmark/source").asText()).isEqualTo("approved-register");
        assertThat(html(reportId)).contains("同口径比较", "正式标杆", "approved-register", "7,000")
                .doesNotContain("[[");
        String frozen = html(reportId);
        JsonNode corrected = publishSales("2099-01", currentVersion, true);
        assertThat(corrected.path("datasetVersionId").asLong()).isNotEqualTo(currentVersion);
        assertThat(html(reportId)).isEqualTo(frozen);
    }

    @Test
    @Order(1001)
    void multiMonthSevenSourceEntrySupportsPerspectiveSwitchAndReducedSections() throws Exception {
        var prior = publishSevenSourceMonth("2096-11", 2500);
        var current = publishSevenSourceMonth("2096-12", 4000);
        String[][] perspectives = {
                {"ENTERPRISE", "OPERATIONS_OVERVIEW", "PROFIT_BREAKDOWN", "BUDGET_ATTAINMENT",
                        "ORDERS_AND_USERS", "INVENTORY_AND_FULFILLMENT", "KEY_CHANGES"},
                {"SALES", "REVENUE_AND_BUDGET", "ORDER_VALUE", "REFUNDS_AND_REPURCHASE",
                        "PRODUCT_CONTRIBUTION", "SALES_REVIEW"},
                {"MANUFACTURING", "COST_OVERVIEW", "COST_COMPONENTS", "COST_AND_MARGIN",
                        "INVENTORY_AND_PICKING", "EXCEPTION_REVIEW"}
        };
        long[] currentReports = new long[perspectives.length];
        for (int index = 0; index < perspectives.length; index++) {
            long priorId = generate(monthlyOutline("2096-11", prior.release(), prior.resultIds(), perspectives[index]))
                    .path("id").asLong();
            var priorSnapshot = json.readTree(settled(priorId, "DRAFT").path("jsonBody").asText());
            long currentId = generate(monthlyOutline("2096-12", current.release(), current.resultIds(), perspectives[index]))
                    .path("id").asLong();
            var currentSnapshot = json.readTree(settled(currentId, "DRAFT").path("jsonBody").asText());
            currentReports[index] = currentId;
            assertThat(priorSnapshot.path("period").asText()).isEqualTo("2096-11");
            assertThat(priorSnapshot.path("datasetVersion").asText())
                    .isEqualTo(prior.versionLabel());
            assertThat(currentSnapshot.path("period").asText()).isEqualTo("2096-12");
            assertThat(currentSnapshot.path("datasetVersion").asText())
                    .isEqualTo(current.versionLabel());
            assertThat(currentSnapshot.path("sections").size()).isEqualTo(perspectives[index].length - 1);
            assertThat(currentSnapshot.path("chapters").size()).isEqualTo(perspectives[index].length - 1);
            assertThat(currentSnapshot.path("metrics").size()).isEqualTo(14);
            assertThat(currentSnapshot.at("/metrics/6/comparison/previous/period").asText()).isEqualTo("2096-11");
            assertThat(currentSnapshot.at("/metrics/6/comparison/previous/datasetVersionId").asLong())
                    .isEqualTo(prior.release());
            assertThat(currentSnapshot.at("/metrics/6/comparison/previous/resultId").asLong()).isPositive();
            assertThat(currentSnapshot.at("/metrics/6/comparison/previous/metricVersion").asText())
                    .isEqualTo(currentSnapshot.at("/metrics/6/metricVersion").asText());
            assertThat(currentSnapshot.at("/metrics/6/comparison/previous/formulaSnapshot").asText())
                    .isEqualTo(currentSnapshot.at("/metrics/6/formulaSnapshot").asText());
            assertThat(currentSnapshot.at("/metrics/7/comparison/yearAgo/status").asText()).isEqualTo("MISSING");
            assertThat(currentSnapshot.at("/metrics/7/comparison/yearAgo/reason").asText())
                    .isEqualTo("MISSING_HISTORY");
            assertThat(currentSnapshot.at("/metrics/7/value").decimalValue()).isEqualByComparingTo("0.055641");
            assertThat(currentSnapshot.at("/metrics/7/comparison/previous/value").decimalValue())
                    .isEqualByComparingTo("0.034775");
            assertThat(currentSnapshot.at("/metrics/7/comparison/previous/delta").decimalValue())
                    .isEqualByComparingTo("0.020866");
            assertThat(currentSnapshot.at("/metrics/7/comparison/previous/percentagePoints").decimalValue())
                    .isEqualByComparingTo("2.086600");
            for (JsonNode chapter : currentSnapshot.path("chapters")) {
                assertThat(chapter.path("status").asText()).isEqualTo("VERIFIED");
            }
        }

        var reduced = monthlyOutline("2096-12", current.release(), current.resultIds(),
                new String[]{"SALES", "ORDER_VALUE"});
        long reducedId = generate(reduced).path("id").asLong();
        var reducedSnapshot = json.readTree(settled(reducedId, "DRAFT").path("jsonBody").asText());
        assertThat(reducedSnapshot.path("sections").toString()).isEqualTo("[\"ORDER_VALUE\"]");
        assertThat(reducedSnapshot.path("chapters")).hasSize(1);
        assertThat(reducedSnapshot.at("/chapters/0/status").asText()).isEqualTo("VERIFIED");
        String frozen = html(currentReports[0]);
        assertThat(frozen).contains("同口径比较", "百分点", "#" + prior.release(), "#" + current.release(),
                        "<svg", "2096-11", "2096-12", "营业收入", "口径版本", "企业口径", "1.13")
                .doesNotContain("[[", "客单价口径与依据", "<script", "buyer-", "PRIVATE-", "test-writer");
        publishSevenSourceMonth("2096-12", 5000, current.release());
        assertThat(html(currentReports[0])).isEqualTo(frozen);
    }

    @Test
    @Order(1025)
    void readerFindsTheOriginalOutlineByMonthPerspectiveAndReportNumber() throws Exception {
        String month = "2093-09";
        var facts = publishSevenSourceMonth(month, 2500);
        var request = monthlyOutline(month, facts.release(), facts.resultIds(), new String[]{"SALES", "ORDER_VALUE"});
        request.putObject("sectionTitles").put("ORDER_VALUE", "Original order value");
        long first = generate(request).path("id").asLong();
        var saved = settled(first, "DRAFT");
        long next = generate(monthlyOutline(month, facts.release(), facts.resultIds(),
                new String[]{"SALES", "REFUNDS_AND_REPURCHASE", "ORDER_VALUE"})).path("id").asLong();
        settled(next, "DRAFT");
        long other = generate(monthlyOutline(month, facts.release(), facts.resultIds(),
                new String[]{"MANUFACTURING", "COST_OVERVIEW"})).path("id").asLong();
        settled(other, "DRAFT");

        var query = get(REPORTS).header("Authorization", "Bearer reader").param("period", month)
                .param("perspective", "SALES");
        var matches = data(query);
        assertThat(matches).hasSize(2);
        assertThat(matches.at("/0/id").asLong()).isEqualTo(next);
        var original = matches.get(1);
        assertThat(original.path("id").asLong()).isEqualTo(first);
        assertThat(original.path("period").asText()).isEqualTo(month);
        assertThat(original.path("perspective").asText()).isEqualTo("SALES");
        assertThat(original.path("datasetVersionId").asLong()).isEqualTo(facts.release());
        assertThat(original.path("datasetVersion").asText()).isEqualTo(facts.versionLabel());
        assertThat(original.path("createdByName").asText()).isEqualTo("writer");
        assertThat(original.path("createdAt")).isEqualTo(saved.path("createdAt"));
        assertThat(original.path("sections").toString()).isEqualTo("[\"ORDER_VALUE\"]");
        assertThat(original.at("/sectionTitles/ORDER_VALUE").asText()).isEqualTo("Original order value");
        assertThat(data(query.param("beforeId", String.valueOf(next)))).containsExactly(original);
        assertThat(data(get(REPORTS).header("Authorization", "Bearer other-tenant").param("period", month)
                .param("tenantId", String.valueOf(TENANT)))).isEmpty();
    }

    @Test
    @Order(1026)
    void readerComparesStoredResultsAndReopensTheOriginalAfterCorrections() throws Exception {
        String month = "2093-11";
        String templates = "/api/v1/insight/report-templates";
        var draft = json.createObjectNode().put("name", "History").put("perspective", "SALES").put("scope", "ALL");
        draft.putArray("sections").add("ORDER_VALUE").add("REFUNDS_AND_REPURCHASE");
        draft.putObject("sectionTitles").put("ORDER_VALUE", "Original title");
        var original = data(post(templates).header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(draft.toString()));
        var left = publishSevenSourceMonth(month, 71690);
        var request = monthlyOutline(month, left.release(), left.resultIds(),
                new String[]{"SALES", "ORDER_VALUE", "REFUNDS_AND_REPURCHASE"});
        long base = generate(request.put("templateId", original.path("id").asLong()).put("templateVersion", 1))
                .path("id").asLong();
        var frozen = settled(base, "DRAFT");
        String offline = html(base);
        draft.put("expectedVersion", 1).putArray("sections").add("ORDER_VALUE");
        draft.putObject("sectionTitles").put("ORDER_VALUE", "Updated title");
        var updated = data(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put(templates + "/{id}", original.path("id").asLong()).header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(draft.toString()));
        var right = publishSevenSourceMonth(month, 71590, left.release());
        var aovOnly = json.createArrayNode().add(right.resultIds().get(6));
        var reduced = monthlyOutline(month, right.release(), aovOnly, new String[]{"SALES", "ORDER_VALUE"});
        long target = generate(reduced.put("templateId", updated.path("id").asLong()).put("templateVersion", 2))
                .path("id").asLong();
        settled(target, "DRAFT");
        var diff = comparison(base, target);
        assertThat(diff.at("/base/id").asLong()).isEqualTo(base);
        assertThat(diff.at("/target/id").asLong()).isEqualTo(target);
        assertThat(diff.at("/base/templateVersion").asInt()).isOne();
        assertThat(diff.at("/target/templateVersion").asInt()).isEqualTo(2);
        assertThat(diff.at("/base/sectionTitles/ORDER_VALUE").asText()).isEqualTo("Original title");
        assertThat(diff.at("/target/sectionTitles/ORDER_VALUE").asText()).isEqualTo("Updated title");
        assertThat(diff.at("/base/sections").size()).isEqualTo(2);
        assertThat(diff.at("/target/sections").size()).isOne();
        assertThat(diff.at("/base/datasetVersionId").asLong()).isEqualTo(left.release());
        assertThat(diff.at("/target/datasetVersionId").asLong()).isEqualTo(right.release());
        var amount = difference(diff, "AOV");
        assertThat(amount.path("base").decimalValue()).isEqualByComparingTo("100");
        assertThat(amount.path("target").decimalValue()).isEqualByComparingTo("150");
        assertThat(amount.path("delta").decimalValue()).isEqualByComparingTo("50");
        assertThat(amount.at("/baseMetric/resultId").asLong()).isEqualTo(left.resultIds().get(6).asLong());
        assertThat(amount.at("/targetMetric/resultId").asLong()).isEqualTo(right.resultIds().get(6).asLong());
        var missing = difference(diff, "REFUND_RATE");
        assertThat(missing.hasNonNull("delta")).isFalse();
        assertThat(missing.path("reason").asText()).isEqualTo("MISSING_METRIC");
        assertThat(difference(comparison(target, base), "AOV").path("delta").decimalValue())
                .isEqualByComparingTo("-50");
        assertThat(data(get(REPORTS + "/{id}", base).header("Authorization", "Bearer reader"))).isEqualTo(frozen);
        String resultPath = "/api/v1/insight/pack-metrics/results/{id}";
        long originalId = amount.at("/baseMetric/resultId").asLong();
        var evidence = data(get(resultPath, originalId).header("Authorization", "Bearer reader"));
        assertThat(evidence.path("datasetVersionId").asLong()).isEqualTo(left.release());
        assertThat(evidence.path("value").decimalValue()).isEqualByComparingTo("100");
        api.perform(get(resultPath, originalId).header("Authorization", "Bearer other-tenant"))
                .andExpect(status().isBadRequest());
        assertThat(html(base)).isEqualTo(offline).contains("Original title").doesNotContain("Updated title");
        assertThat(html(target)).contains("Updated title").doesNotContain("Original title");
    }

    @Test
    @Order(1027)
    void comparisonUsesTwoDistinctVisibleReportsAndExpressesRateChangesInPoints() throws Exception {
        var first = publishSevenSourceMonth("2094-04", 2500);
        var second = publishSevenSourceMonth("2094-05", 4000);
        String[] sections = {"SALES", "REFUNDS_AND_REPURCHASE"};
        long left = generate(monthlyOutline("2094-04", first.release(), first.resultIds(), sections)).path("id").asLong();
        settled(left, "DRAFT");
        long right = generate(monthlyOutline("2094-05", second.release(), second.resultIds(), sections)).path("id").asLong();
        settled(right, "DRAFT");
        var diff = comparison(left, right);
        assertThat(diff.at("/base/period").asText()).isEqualTo("2094-04");
        assertThat(diff.at("/target/period").asText()).isEqualTo("2094-05");
        var rate = difference(diff, "REFUND_RATE");
        assertThat(rate.path("delta").decimalValue()).isEqualByComparingTo("0.020866");
        assertThat(rate.path("percentagePoints").decimalValue()).isEqualByComparingTo("2.0866");
        assertThat(difference(diff, "REPURCHASE_RATE").path("delta").isNumber()).isTrue();
        assertThat(difference(diff, "REPURCHASE_RATE").path("delta").decimalValue()).isZero();
        api.perform(get(REPORTS + "/{id}/compare", left).param("againstId", String.valueOf(left))
                .header("Authorization", "Bearer reader")).andExpect(status().isBadRequest());
        for (String suffix : new String[]{"", "/html", "/compare?againstId=" + left}) {
            api.perform(get(REPORTS + "/" + right + suffix).header("Authorization", "Bearer other-tenant")
                    .header("X-AS-Tenant", TENANT)).andExpect(status().isBadRequest());
        }
    }

    @Test
    @Order(1028)
    @Sql(statements = """
            INSERT INTO insight_report (tenant_id, period, scope, json_body, html_body) VALUES
            (916, '2020-04', 'ALL', '{"datasetVersion":"v-old","sections":["METRICS"],
             "template":{"name":"Archived","version":4},"metrics":[{"code":"REV","value":347,"unit":"CNY"}]}',
             '<p>Original report: 347 CNY</p>'),
            (916, '2020-04', 'ALL', '{"metrics":[{"code":"REV","value":450,"unit":"CNY"}]}', null),
            (917, '2020-04', 'ALL', '{"metrics":[{"code":"REV","value":900}]}', '<p>Other tenant</p>');
            """)
    void legacyReportsDoNotAcquireNewSectionsDefinitionsOrEvidenceWhileReopening() throws Exception {
        var matches = data(get(REPORTS).header("Authorization", "Bearer reader")
                .param("period", "2020-04").param("perspective", "LEGACY"));
        assertThat(matches).hasSize(2);
        long left = matches.at("/1/id").asLong();
        long right = matches.at("/0/id").asLong();
        assertThat(matches.at("/1/templateVersion").asInt()).isEqualTo(4);
        assertThat(matches.at("/1/sections").toString()).isEqualTo("[\"METRICS\"]");
        assertThat(matches.at("/0/sections")).isEmpty();
        var diff = comparison(left, right);
        assertThat(diff.at("/metrics/0/reason").asText()).isEqualTo("INCOMPARABLE_DEFINITION");
        assertThat(diff.at("/metrics/0").hasNonNull("delta")).isFalse();
        assertThat(diff.at("/metrics/0/baseMetric").hasNonNull("resultId")).isFalse();
        assertThat(html(left)).isEqualTo("<p>Original report: 347 CNY</p>");
        assertThat(html(right)).contains("450 CNY").doesNotContain("resultId");
        var other = data(get(REPORTS).header("Authorization", "Bearer other-tenant").param("period", "2020-04"));
        api.perform(get(REPORTS + "/{id}/compare", right).param("againstId", other.at("/0/id").asText())
                .header("Authorization", "Bearer reader")).andExpect(status().isBadRequest());
    }

    private JsonNode comparison(long base, long target) throws Exception {
        return data(get(REPORTS + "/{id}/compare", target).param("againstId", String.valueOf(base))
                .header("Authorization", "Bearer reader"));
    }

    private static JsonNode difference(JsonNode comparison, String code) {
        for (JsonNode metric : comparison.path("metrics")) {
            if (code.equals(metric.path("code").asText())) return metric;
        }
        throw new AssertionError("Missing snapshot metric: " + code);
    }

    private MonthlyFacts publishSevenSourceMonth(String period, int refundAmount) throws Exception {
        return publishSevenSourceMonth(period, refundAmount, 0);
    }

    private MonthlyFacts publishSevenSourceMonth(String period, int refundAmount, long baseVersion) throws Exception {
        long sales = uploadLedger(period, "sales", new Object[][]{
                {"订单号", "业务日期", "用户ID", "产品编码", "渠道", "含税GMV（元）", "退款金额（元）", "支付状态"},
                {"SAFE-ORDER-1", period + "-01", "SAFE-USER-1", "SAFE-PART-1", "Online", 71890, refundAmount, "已支付"},
                {"SAFE-ORDER-2", period + "-02", "SAFE-USER-2", "SAFE-PART-2", "Offline", 0, 0, "已支付"}});
        long cost = uploadLedger(period, "cost", new Object[][]{
                {"产品编码", "材料成本（元）", "人工成本（元）", "制造费用（元）"},
                {"SAFE-PART-1", 30000, 3000, 5000}, {"SAFE-PART-2", 9000, 2000, 3552},
                {"合计", 39000, 5000, 8552}});
        long expense = uploadLedger(period, "expenses", new Object[][]{
                {"费用科目", "科目类型", "费用金额（元）"}, {"平台扣费", "可变", 1500},
                {"推广投流费", "可变", 2500}, {"包装费", "可变", 500}, {"物流费", "可变", 2000},
                {"售后费用", "可变", 600}, {"销售费用", "可变", 400}, {"管理费用", "管理", 2671},
                {"合计", "", 10171}});
        long service = uploadLedger(period, "support", new Object[][]{
                {"工单编号", "售后类型", "售后费用（元）"}, {"SAFE-SERVICE-1", "维修", 300},
                {"SAFE-SERVICE-2", "维修", 300}});
        long inventory = uploadLedger(period, "inventory", new Object[][]{
                {period.replace("-", "年") + "月存货库存表"},
                {"类别", "期末存货（分）", "期初存货（万元）", "平均存货（元）"},
                {"商品", 4200000, 3.6, 1}, {"合计", 4200000, 3.6, 1}});
        long picking = uploadLedger(period, "picking", new Object[][]{
                {"仓储拣货表"}, {"周次", "总拣货行数", "错误行数", "周准确率"},
                {"第1周", 10, 3, "70%"}, {"第2周", 200, 2, "99%"},
                {"第3周", 500, 2, "99.6%"}, {"第4周", 80, 0, "100%"},
                {"总计", 790, 7, "99.11%"}});
        long budget = uploadLedger(period, "budget", new Object[][]{
                {"目标项", "目标金额（元）"}, {"销售收入", 65000}, {"经营利润", 4000}});
        long release = publishLedgers(period, baseVersion, sales, cost, expense, service, inventory, picking, budget);
        String[] metricCodes = {"SALES_REVENUE", "DIRECT_COST", "GROSS_MARGIN", "VARIABLE_COST", "EXPENSE_RATE",
                "OPERATING_PROFIT", "AOV", "REFUND_RATE", "REPURCHASE_RATE", "INVENTORY_TURNOVER_DAYS",
                "PICKING_ACCURACY", "SKU_AVG_CONTRIBUTION", "SALES_REVENUE_ATTAINMENT", "OPERATING_PROFIT_ATTAINMENT"};
        var resultIds = json.createArrayNode();
        for (String code : metricCodes) {
            var result = data(post("/api/v1/insight/pack-metrics/{code}/execute", code).header("Authorization", WRITER)
                    .param("packCode", PACK).param("period", period).param("datasetVersionId", String.valueOf(release)));
            assertThat(result.path("status").asText()).as(code).isEqualTo("COMPUTED");
            assertThat(result.path("id").asLong()).as(code).isPositive();
            assertThat(result.path("datasetVersionId").asLong()).as(code).isEqualTo(release);
            resultIds.add(result.path("id").asLong());
        }
        var releaseData = data(get("/api/v1/insight/datasets/monthly-releases/{id}", release)
                .header("Authorization", WRITER));
        return new MonthlyFacts(release, resultIds, releaseData.path("version").asText());
    }

    private ObjectNode monthlyOutline(String period, long release, JsonNode resultIds,
                                      String[] perspective) throws Exception {
        var request = json.createObjectNode().put("period", period).put("datasetVersionId", release)
                .put("perspective", perspective[0]);
        var sections = request.putArray("sections");
        for (int index = 1; index < perspective.length; index++) sections.add(perspective[index]);
        var outline = (ObjectNode) data(post(REPORTS + "/outline/confirm").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(request.toString()));
        outline.put("packCode", PACK).put("requestId", UUID.randomUUID().toString());
        outline.set("metricResultIds", resultIds.deepCopy());
        return outline;
    }

    private record MonthlyFacts(long release, JsonNode resultIds, String versionLabel) {
    }

    private ObjectNode confirmed() throws Exception {
        var body = json.createObjectNode().put("period", MONTH).put("datasetVersionId", versionId).put("perspective", "SALES");
        body.putArray("sections").add("ORDER_VALUE");
        ObjectNode outline = (ObjectNode) data(post(REPORTS + "/outline/confirm").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(body.toString()));
        outline.put("packCode", PACK).put("requestId", UUID.randomUUID().toString());
        outline.putArray("metricResultIds").add(aov.path("id").longValue());
        return outline;
    }

    private JsonNode generate(ObjectNode body) throws Exception {
        return data(post(REPORTS + "/generate").header("Authorization", WRITER)
                .contentType(MediaType.APPLICATION_JSON).content(body.toString()));
    }

    private JsonNode settled(long id, String expected) throws Exception {
        var request = get(REPORTS + "/{id}", id).header("Authorization", WRITER);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(data(request).path("status").asText()).isEqualTo(expected));
        return data(request);
    }

    private String html(long id) throws Exception {
        return api.perform(get(REPORTS + "/{id}/html", id).header("Authorization", WRITER))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private JsonNode data(RequestBuilder request) throws Exception {
        var response = api.perform(request).andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).path("data");
    }
}
