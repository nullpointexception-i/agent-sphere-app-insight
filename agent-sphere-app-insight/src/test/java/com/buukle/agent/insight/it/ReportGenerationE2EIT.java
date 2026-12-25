package com.buukle.agent.insight.it;

import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.module.datasource.service.LedgerWorkbookImportService;
import com.buukle.agent.insight.module.metric.service.LedgerComputeService;
import com.buukle.agent.insight.module.report.dto.MonthlyReportRequest;
import com.buukle.agent.insight.module.report.service.MonthlyReportService;
import com.buukle.agent.insight.security.dto.AsClaims;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Real-DB acceptance: import report inputs -> publish -> compute -> deterministic report. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"spring.ai.mcp.server.enabled=false"})
@EnabledIfEnvironmentVariable(named = "INSIGHT_IT", matches = "true")
@Transactional
class ReportGenerationE2EIT {

    private static final long TENANT = 999991L;
    private static final long USER = 9999911L;
    private static final String PERIOD = "2026-10";

    @Autowired private LedgerWorkbookImportService imports;
    @Autowired private LedgerReleaseService releases;
    @Autowired private LedgerComputeService compute;
    @Autowired private MonthlyReportService monthly;
    @Autowired private com.buukle.agent.insight.module.report.service.ReportChapterComposer composer;
    @Autowired private com.buukle.agent.insight.pack.PackRegistry packs;
    @Autowired private ObjectMapper json;

    @Test
    void generatesDeterministicReportWithScreenshotAnchors() throws Exception {
        String path = System.getProperty("ledger.workbook");
        Assumptions.assumeTrue(path != null && Files.exists(Path.of(path)),
                "set -Dledger.workbook to run the report E2E");
        byte[] content = Files.readAllBytes(Path.of(path));
        var imported = imports.importBytes(content, "ledger.xlsx", TENANT, USER, "e2e");
        assertThat(imported.tablesImported()).isGreaterThanOrEqualTo(79);
        for (String month : List.of("2026-06", "2026-07", "2026-08", "2026-09", "2026-10")) {
            releases.publish(TENANT, month, USER, "e2e");
            compute.compute(TENANT, month, USER, "e2e");
        }

        AsClaims claims = new AsClaims(true, USER, "e2e", TENANT, "t", "ACTIVE", List.of(),
                Instant.now().plusSeconds(3600));
        var created = monthly.submit(new MonthlyReportRequest(null, PERIOD, "dept_D00", null), claims);
        assertThat(created.status()).isEqualTo("GENERATING");
        monthly.generate(created.id(), TENANT, USER, null);
        var done = monthly.retry(created.id(), new com.buukle.agent.insight.module.report.dto
                .MonthlyReportRetryRequest(null), claims);
        JsonNode snapshot = json.readTree(done.jsonBody());
        JsonNode chapters = snapshot.get("chapters");
        assertThat(chapters.size()).isEqualTo(6);
        List<String> errors = new java.util.ArrayList<>();
        for (JsonNode chapter : chapters) {
            if (!"VERIFIED".equals(chapter.get("status").asText())) {
                errors.add(chapter.get("code").asText() + ": " + chapter.get("error").asText());
            }
        }
        assertThat(errors).isEmpty();
        JsonNode overview = chapters.get(0).get("facts");
        assertThat(overview.get("kpis").get(0).get("value").decimalValue())
                .isEqualByComparingTo("303.17");
        assertThat(overview.get("kpis").get(2).get("value").decimalValue())
                .isEqualByComparingTo("119.17");
        assertThat(overview.get("ribbon").get(0).get("value").decimalValue())
                .isEqualByComparingTo("613.19");
        assertThat(chapters.get(0).get("headline").asText()).contains("119.17");
        assertThat(chapters.get(4).get("facts").get("cashWeeks").size()).isEqualTo(13);
        assertThat(chapters.get(5).get("facts").get("tables").size()).isEqualTo(4);

        // Department perspective regression: facts resolve through object types (ticket 01).
        var d09 = monthly.submit(new MonthlyReportRequest(null, PERIOD, "dept_D09", null), claims);
        monthly.generate(d09.id(), TENANT, USER, null);
        var d09Done = monthly.retry(d09.id(), new com.buukle.agent.insight.module.report.dto
                .MonthlyReportRetryRequest(null), claims);
        JsonNode d09Chapters = json.readTree(d09Done.jsonBody()).get("chapters");
        assertThat(d09Chapters.size()).isEqualTo(6);
        List<String> d09Errors = new java.util.ArrayList<>();
        for (JsonNode chapter : d09Chapters) {
            if (!"VERIFIED".equals(chapter.get("status").asText())) {
                d09Errors.add(chapter.get("code").asText() + ": " + chapter.get("error").asText());
            }
        }
        assertThat(d09Errors).isEmpty();
        JsonNode d09Overview = d09Chapters.get(0).get("facts");
        assertThat(d09Overview.get("kpis").get(0).get("code").asText()).isEqualTo("d09_inv_snapshot");
        assertThat(d09Overview.get("kpis").get(0).get("value").decimalValue())
                .isEqualByComparingTo("25");
        assertThat(d09Overview.get("kpis").get(0).get("status").asText()).isEqualTo("COMPUTED");
        assertThat(d09Chapters.get(1).get("title").asText()).isEqualTo("月末库存结构");
        assertThat(d09Chapters.get(4).get("facts").get("cashWeeks").size()).isEqualTo(0);

        // Computed drill views recomputed from the frozen release (ticket 03).
        var basis = monthly.drill(created.id(), TENANT, "computed:monthly-basis", PERIOD);
        assertThat(basis.rows()).hasSize(1);
        assertThat(basis.rows().get(0).get("产量")).isEqualTo("1500");
        assertThat(basis.rows().get(0).get("收入")).isEqualTo("3031659.12");
        var recovery = monthly.drill(created.id(), TENANT, "computed:overdue-recovery", PERIOD);
        assertThat(recovery.rows()).isNotEmpty();
        assertThat(recovery.rows().stream()
                .map(row -> new java.math.BigDecimal(row.get("计入旧欠回收_元")))
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add))
                .isEqualByComparingTo("0");

        // Specialty chapters assemble from the real workbook (tickets 04/05), before enablement.
        var ledger = packs.require("operations-ledger");
        var d01Ctx = monthly.composeContext(TENANT, PERIOD, "dept_D01");
        var d01Chapter = ledger.reportTemplates().stream()
                .filter(template -> "dept_D01".equals(template.code())).findFirst().orElseThrow()
                .chapters().get(0);
        JsonNode d01Kpis = json.readTree(json.writeValueAsString(
                composer.compose(d01Ctx, d01Chapter).facts())).get("pages").get(0).get("facts").get("kpis");
        assertThat(d01Kpis.get(0).get("value").decimalValue()).isEqualByComparingTo("303.17");
        assertThat(d01Kpis.get(1).get("value").decimalValue()).isEqualByComparingTo("54.14");
        assertThat(d01Kpis.get(2).get("value").decimalValue()).isEqualByComparingTo("10.56");
        assertThat(d01Kpis.get(3).get("value").decimalValue()).isEqualByComparingTo("57.62");
        assertThat(d01Kpis.get(4).get("value").decimalValue()).isEqualByComparingTo("277.06");
        assertThat(d01Kpis.get(5).get("value").decimalValue()).isEqualByComparingTo("5.57");

        var d06Ctx = monthly.composeContext(TENANT, PERIOD, "dept_D06");
        var d06Chapter = ledger.reportTemplates().stream()
                .filter(template -> "dept_D06".equals(template.code())).findFirst().orElseThrow()
                .chapters().get(0);
        JsonNode d06Kpis = json.readTree(json.writeValueAsString(
                composer.compose(d06Ctx, d06Chapter).facts())).get("pages").get(0).get("facts").get("kpis");
        assertThat(d06Kpis.get(0).get("value").decimalValue()).isEqualByComparingTo("1500");
        assertThat(d06Kpis.get(1).get("value").decimalValue()).isEqualByComparingTo("83.33");
        assertThat(d06Kpis.get(2).get("value").decimalValue()).isEqualByComparingTo("926.94");
        assertThat(d06Kpis.get(3).get("value").decimalValue()).isEqualByComparingTo("97.27");
        assertThat(d06Kpis.get(4).get("value").decimalValue()).isEqualByComparingTo("83.7875");
        assertThat(d06Kpis.get(5).get("value").decimalValue()).isEqualByComparingTo("1004220.40");

        // Sector boards (ticket 07): customer joins and cross-month recovery from the real workbook.
        var salesCtx = monthly.composeContext(TENANT, PERIOD, "sector_sales");
        var salesTemplate = ledger.reportTemplates().stream()
                .filter(template -> "sector_sales".equals(template.code())).findFirst().orElseThrow();
        var salesRevenue = composer.compose(salesCtx, salesTemplate.chapters().get(0));
        JsonNode salesKpi = json.readTree(json.writeValueAsString(salesRevenue.facts()))
                .get("pages").get(0).get("facts").get("kpis").get(0);
        assertThat(salesKpi.get("value").decimalValue()).isEqualByComparingTo("3031659.12");
        var salesReview = composer.compose(salesCtx, salesTemplate.chapters().get(4));
        JsonNode reviewSeries = json.readTree(json.writeValueAsString(salesReview.facts()))
                .get("pages").get(0).get("facts").get("series");
        assertThat(reviewSeries.get(0).get("title").asText()).isEqualTo("上月逾期账款，本月收回多少");
        assertThat(reviewSeries.get(0).get("series").get(0).get("values").get(0).decimalValue())
                .isEqualByComparingTo("0");

        var prodCtx = monthly.composeContext(TENANT, PERIOD, "sector_production");
        var prodTemplate = ledger.reportTemplates().stream()
                .filter(template -> "sector_production".equals(template.code())).findFirst().orElseThrow();
        var prodOutput = composer.compose(prodCtx, prodTemplate.chapters().get(0));
        JsonNode prodKpi = json.readTree(json.writeValueAsString(prodOutput.facts()))
                .get("pages").get(0).get("facts").get("kpis").get(0);
        assertThat(prodKpi.get("value").decimalValue()).isEqualByComparingTo("1500");
    }
}
