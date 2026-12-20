package com.buukle.agent.insight.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.buukle.agent.insight.module.metric.controller.MetricFavoriteController;
import com.buukle.agent.insight.module.metric.controller.PackMetricController;
import com.buukle.agent.insight.module.report.controller.ReportController;
import com.buukle.agent.insight.module.report.controller.ReportTemplateController;
import com.buukle.agent.insight.pack.PackActivationService;
import com.buukle.agent.insight.security.dto.AsClaims;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Exercises V89 to V90 against old tenant rows and public read paths. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"spring.ai.mcp.server.enabled=false", "spring.flyway.target=89"})
@EnabledIfEnvironmentVariable(named = "INSIGHT_IT", matches = "true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LegacyMetricMigrationIT {
    private static final String PACK = "manufacturing";
    private static final String OLD_CODE = "REV";
    private static final String CURRENT_CODE = "SALES_REVENUE";
    private static final String PERIOD = "2026-10";
    private static final String CURRENT_FORMULA =
            "round((sumPaid(gross_gmv) - sumPaid(refund_amount)) / 1.13, 0)";
    private static final long TENANT_A = 2601L;
    private static final long TENANT_B = 2602L;
    private static final long USER_A = 26011L;
    private static final long USER_B = 26022L;

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private PackActivationService activation;
    @Autowired private PackMetricController metrics;
    @Autowired private MetricFavoriteController favorites;
    @Autowired private ReportController reports;
    @Autowired private ReportTemplateController templates;

    private MockMvc api;
    private final Map<Long, TenantFixture> fixtures = new LinkedHashMap<>();

    @BeforeAll
    void prepareUpgradeFixture() throws Exception {
        seedTenant(TENANT_A, USER_A, "tenant-a-report");
        seedTenant(TENANT_B, USER_B, "tenant-b-report");
        assertThat(schemaVersion()).isEqualTo("89");

        migrateToV90();
        migrateToV90();

        api = MockMvcBuilders.standaloneSetup(metrics, favorites, reports, templates)
                .setMessageConverters(new StringHttpMessageConverter(),
                        new MappingJackson2HttpMessageConverter(json))
                .build();
    }

    @Test
    void upgradesBothTenantsWithoutRewritingHistoryOrSubstitutingAnUnequalMetric() throws Exception {
        assertThat(schemaVersion()).isEqualTo("90.27");
        for (long tenantId : List.of(TENANT_A, TENANT_B)) {
            TenantFixture fixture = fixtures.get(tenantId);
            assertThat(count("insight_metric_definition", tenantId, OLD_CODE))
                    .as("old definition count for tenant %s", tenantId)
                    .isEqualTo(fixture.oldDefinitionCount());
            assertThat(jdbc.queryForObject(
                    "SELECT status FROM insight_metric_definition WHERE tenant_id = ? AND metric_code = ?",
                    String.class, tenantId, OLD_CODE)).isEqualTo("LEGACY");
            assertThat(jdbc.queryForObject(
                    "SELECT status FROM insight_metric WHERE tenant_id = ? AND code = ?",
                    String.class, tenantId, OLD_CODE)).isEqualTo("LEGACY");
            assertThat(count("insight_metric_result", tenantId, OLD_CODE))
                    .isEqualTo(fixture.oldResultCount());
            assertThat(json.readTree(jdbc.queryForObject(
                    "SELECT json_body::text FROM insight_report WHERE id = ?", String.class,
                    fixture.reportId()))).isEqualTo(json.readTree(fixture.reportBody()));
            assertThat(jdbc.queryForObject(
                    "SELECT sections::text FROM insight_report_template WHERE id = ?", String.class,
                    fixture.templateId())).isEqualTo(fixture.templateSections());
            assertThat(jdbc.queryForObject(
                    "SELECT version FROM insight_dataset_version WHERE id = ?", String.class,
                    fixture.datasetVersionId())).isEqualTo("legacy-v1");
        }

        // Activation is the real registration caller. It must update existing rows, not duplicate them.
        activation.activate(TENANT_A, PACK, null, USER_A, "reviewer-a");
        activation.activate(TENANT_A, PACK, null, USER_A, "reviewer-a");
        activation.activate(TENANT_B, PACK, null, USER_B, "reviewer-b");
        activation.activate(TENANT_B, PACK, null, USER_B, "reviewer-b");
        for (long tenantId : List.of(TENANT_A, TENANT_B)) {
            assertThat(count("insight_metric_definition", tenantId, CURRENT_CODE)).isEqualTo(1);
            assertThat(count("insight_pack_binding", tenantId, PACK)).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                    "SELECT config::text FROM insight_pack_binding WHERE tenant_id = ? AND pack_code = ?",
                    String.class, tenantId, PACK)).contains("keep");
            assertThat(count("insight_metric_definition", tenantId, OLD_CODE)).isEqualTo(1);
        }

        JsonNode tenantADefinitions = data(get("/api/v1/insight/pack-metrics/definitions")
                .param("packCode", PACK).requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(TENANT_A)));
        assertThat(tenantADefinitions).hasSize(14);
        assertThat(tenantADefinitions.findValuesAsText("code")).contains(CURRENT_CODE)
                .doesNotContain(OLD_CODE);
        JsonNode current = find(tenantADefinitions, "code", CURRENT_CODE);
        assertThat(current.path("formula").asText()).isEqualTo(CURRENT_FORMULA);
        assertThat(current.path("formula").asText()).isNotEqualTo("sum(net_revenue)");

        api.perform(post("/api/v1/insight/pack-metrics/{code}/execute", OLD_CODE)
                        .param("packCode", PACK)
                        .param("period", PERIOD)
                        .param("datasetVersionId", String.valueOf(fixtures.get(TENANT_A).datasetVersionId()))
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(TENANT_A)))
                .andExpect(status().isBadRequest());

        JsonNode oldResults = data(get("/api/v1/insight/pack-metrics/results")
                .param("packCode", PACK).param("metricCode", OLD_CODE).param("period", PERIOD)
                .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(TENANT_A)));
        assertThat(oldResults).hasSize(1);
        assertThat(oldResults.get(0).path("metricCode").asText()).isEqualTo(OLD_CODE);
        assertThat(oldResults.get(0).path("value").intValue()).isEqualTo(123);

        JsonNode favoritesA = data(get("/api/v1/insight/metric-favorites")
                .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(TENANT_A)));
        JsonNode favoritesB = data(get("/api/v1/insight/metric-favorites")
                .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(TENANT_B)));
        assertThat(favoritesA.size()).isEqualTo(2);
        assertThat(favoritesA.get(0).asText()).isEqualTo(OLD_CODE);
        assertThat(favoritesA.get(1).asText()).isEqualTo(CURRENT_CODE);
        assertThat(favoritesB.size()).isEqualTo(1);
        assertThat(favoritesB.get(0).asText()).isEqualTo(OLD_CODE);

        JsonNode visibleTemplates = data(get("/api/v1/insight/report-templates")
                .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(TENANT_A)));
        assertThat(visibleTemplates).isEmpty();
        assertThat(jdbc.queryForObject(
                "SELECT perspective FROM insight_report_template WHERE id = ?", String.class,
                fixtures.get(TENANT_A).templateId())).isEqualTo("LEGACY");

        TenantFixture tenantA = fixtures.get(TENANT_A);
        JsonNode saved = data(get("/api/v1/insight/reports/{id}", tenantA.reportId())
                .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(TENANT_A)));
        assertThat(saved.path("jsonBody").asText()).contains("REV", "123");
        assertThat(html(tenantA.reportId(), TENANT_A)).contains("REV", "123", "legacy-report");
        api.perform(get("/api/v1/insight/reports/{id}", tenantA.reportId())
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(TENANT_B)))
                .andExpect(status().isBadRequest());
        api.perform(get("/api/v1/insight/reports/{id}/html", tenantA.reportId())
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(TENANT_B)))
                .andExpect(status().isBadRequest());

        rollbackWriteDrill(tenantA);
        assertThat(html(tenantA.reportId(), TENANT_A)).contains("legacy-report");
        assertThat(count("insight_metric_definition", TENANT_A, OLD_CODE))
                .isEqualTo(tenantA.oldDefinitionCount());
        assertThat(count("insight_metric_result", TENANT_A, OLD_CODE))
                .isEqualTo(tenantA.oldResultCount());
    }

    private void migrateToV90() {
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .target(MigrationVersion.fromVersion("90.27"))
                .load()
                .migrate();
    }

    private void seedTenant(long tenantId, long userId, String reportMarker) {
        long datasetId = jdbc.queryForObject(
                "INSERT INTO insight_dataset (tenant_id, name, entity, grain, status, delete_flag) "
                        + "VALUES (?, ?, 'order_line', 'month', 'PUBLISHED', FALSE) RETURNING id",
                Long.class, tenantId, "Legacy dataset " + tenantId);
        long versionId = jdbc.queryForObject(
                "INSERT INTO insight_dataset_version "
                        + "(tenant_id, dataset_id, version, status, as_of, row_count, delete_flag) "
                        + "VALUES (?, ?, 'legacy-v1', 'RELEASED', DATE '2026-10-01', 1, FALSE) RETURNING id",
                Long.class, tenantId, datasetId);
        jdbc.update("INSERT INTO insight_pack_binding "
                        + "(tenant_id, pack_code, pack_version, status, config, delete_flag, created_by, created_by_name) "
                        + "VALUES (?, ?, '1.0.0', 'ACTIVE', ?::jsonb, FALSE, ?, ?)",
                tenantId, PACK, "{\"personal\":\"keep\"}", userId, "reviewer");
        insertDefinition(tenantId, OLD_CODE, "Legacy revenue", "sum(net_revenue)", false);
        insertDefinition(tenantId, CURRENT_CODE, "Revenue", CURRENT_FORMULA, false);
        jdbc.update("INSERT INTO insight_metric "
                        + "(tenant_id, code, name, unit, aggregation, grain, source, definition, limitations, version, status, delete_flag) "
                        + "VALUES (?, ?, 'Legacy revenue', 'CNY', 'SUM', 'order_line', 'net_revenue', "
                        + "'legacy formula', 'history only', '1.0', 'ACTIVE', FALSE)", tenantId, OLD_CODE);
        long resultId = jdbc.queryForObject("INSERT INTO insight_metric_result "
                        + "(tenant_id, pack_code, metric_code, metric_version, dataset_version_id, period, as_of, "
                        + "scope_type, value, numerator, denominator, unit, formula_snapshot, source_ref, status, delete_flag) "
                        + "VALUES (?, ?, ?, '1.0.0', ?, ?, DATE '2026-10-01', 'ALL', 123, 123, 1, 'CNY', "
                        + "'sum(net_revenue)', '{\"rowCount\":1}'::jsonb, 'COMPUTED', FALSE) RETURNING id",
                Long.class, tenantId, PACK, OLD_CODE, versionId, PERIOD);
        jdbc.update("INSERT INTO insight_metric_favorite (tenant_id, user_id, metric_code) VALUES (?, ?, ?)",
                tenantId, userId, OLD_CODE);
        if (tenantId == TENANT_A) {
            jdbc.update("INSERT INTO insight_metric_favorite (tenant_id, user_id, metric_code) VALUES (?, ?, ?)",
                    tenantId, userId, CURRENT_CODE);
        }
        long templateId = jdbc.queryForObject("INSERT INTO insight_report_template "
                        + "(tenant_id, name, scope, sections, status, version, remark, delete_flag, template_key, "
                        + "perspective, section_titles, display_params) "
                        + "VALUES (?, 'Personal legacy template', 'ALL', '[\"METRICS\"]'::jsonb, 'PUBLISHED', 1, "
                        + "'personal setting', FALSE, ?, 'LEGACY', '{}'::jsonb, '{\"rankLimit\":3}'::jsonb) RETURNING id",
                Long.class, tenantId, "legacy-template-" + tenantId);
        String reportBody = "{\"period\":\"2026-10\",\"datasetVersion\":\"legacy-v1\","
                + "\"metrics\":[{\"code\":\"REV\",\"value\":123,\"resultId\":" + resultId + "}]}";
        long reportId = jdbc.queryForObject("INSERT INTO insight_report "
                        + "(tenant_id, dataset_version_id, period, scope, status, template_id, template_name, "
                        + "template_version, section_codes, json_body, html_body, review_status, delete_flag, created_by, created_by_name) "
                        + "VALUES (?, ?, ?, 'ALL', 'DRAFT', ?, 'Personal legacy template', 1, '[\"METRICS\"]'::jsonb, "
                        + "?::jsonb, ?, 'DRAFT', FALSE, ?, ?) RETURNING id",
                Long.class, tenantId, versionId, PERIOD, templateId, reportBody,
                "<html><body><p>legacy-report REV 123 CNY</p></body></html>", userId, reportMarker);
        fixtures.put(tenantId, new TenantFixture(datasetId, versionId, resultId, templateId, reportId,
                reportBody, "[\"METRICS\"]", 1, 1));
    }

    private void insertDefinition(long tenantId, String code, String name, String formula, boolean legacy) {
        jdbc.update("INSERT INTO insight_metric_definition "
                        + "(tenant_id, pack_code, metric_code, name, unit, aggregation, formula, grain, time_basis, "
                        + "kind, version, status, delete_flag, department, definition, limitations, tags) "
                        + "VALUES (?, ?, ?, ?, 'CNY', 'SUM', ?, 'order_line', 'business_date', ?, '1.0.0', 'ACTIVE', "
                        + "FALSE, 'Finance', ?, 'history only', '[]'::jsonb)",
                tenantId, PACK, code, name, formula, legacy ? "LEGACY" : "REGISTERED", name);
    }

    private void rollbackWriteDrill(TenantFixture fixture) throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE insight_report SET html_body = ? WHERE id = ?")) {
                statement.setString(1, "<html>uncommitted overwrite</html>");
                statement.setLong(2, fixture.reportId());
                statement.executeUpdate();
            }
            connection.rollback();
        }
    }

    private String schemaVersion() {
        return jdbc.queryForObject("SELECT version::text FROM flyway_schema_history "
                + "WHERE success = TRUE ORDER BY installed_rank DESC LIMIT 1", String.class);
    }

    private int count(String table, long tenantId, String code) {
        String column = "insight_metric_definition".equals(table) || "insight_metric_result".equals(table)
                ? "metric_code" : "insight_pack_binding".equals(table) ? "pack_code" : "code";
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE tenant_id = ? AND " + column + " = ?",
                Integer.class, tenantId, code);
    }

    private JsonNode data(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        String body = api.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).path("data");
    }

    private String html(long reportId, long tenantId) throws Exception {
        return api.perform(get("/api/v1/insight/reports/{id}/html", reportId)
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims(tenantId)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static JsonNode find(JsonNode items, String field, String value) {
        for (JsonNode item : items) {
            if (value.equals(item.path(field).asText())) {
                return item;
            }
        }
        throw new AssertionError("missing " + field + "=" + value + " in " + items);
    }

    private static AsClaims claims(long tenantId) {
        long userId = tenantId == TENANT_A ? USER_A : USER_B;
        return new AsClaims(true, userId, "reviewer", tenantId, "tenant", "ACTIVE",
                List.of("ANALYST"), Instant.MAX);
    }

    private record TenantFixture(long datasetId, long datasetVersionId, long resultId, long templateId,
                                long reportId, String reportBody, String templateSections,
                                int oldDefinitionCount, int oldResultCount) {
    }
}
