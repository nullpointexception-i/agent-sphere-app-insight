package com.buukle.agent.insight.it;

import com.buukle.agent.insight.module.dataset.mapper.LedgerRowMapper;
import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.module.datasource.service.LedgerWorkbookImportService;
import com.buukle.agent.insight.module.metric.service.LedgerComputeService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Persistent data landing for the shared tenant (no rollback): import the ledger workbook with
 * the current pack bindings, then publish and compute every business month. Run with
 * INSIGHT_LAND=true, -Dledger.workbook=... and optional -Dledger.tenant (default 1).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"spring.ai.mcp.server.enabled=false"})
@EnabledIfEnvironmentVariable(named = "INSIGHT_LAND", matches = "true")
class LedgerLandingIT {

    private static final long USER = 1L;
    private static final List<String> MONTHS = List.of("2026-06", "2026-07", "2026-08",
            "2026-09", "2026-10", "2026-11", "2026-12");

    @Autowired private LedgerWorkbookImportService imports;
    @Autowired private LedgerReleaseService releases;
    @Autowired private LedgerComputeService compute;
    @Autowired private LedgerRowMapper rows;
    @Autowired private ObjectMapper json;

    @Test
    void landsWorkbookAndPublishesEveryMonth() throws Exception {
        String path = System.getProperty("ledger.workbook");
        Assumptions.assumeTrue(path != null && Files.exists(Path.of(path)),
                "set -Dledger.workbook to run the landing");
        long tenant = Long.getLong("ledger.tenant", 1L);
        byte[] content = Files.readAllBytes(Path.of(path));
        var imported = imports.importBytes(content, "ledger.xlsx", tenant, USER, "landing");
        System.out.println("[landing] tablesImported=" + imported.tablesImported());
        assertThat(imported.tablesImported()).isGreaterThanOrEqualTo(100);

        for (String month : MONTHS) {
            releases.publish(tenant, month, USER, "landing");
            compute.compute(tenant, month, USER, "landing");
            Map<String, Long> sources = releases.monthSources(tenant, month);
            System.out.println("[landing] " + month + " chainSources=" + sources.size());
            assertThat(sources.size()).isGreaterThanOrEqualTo(62);
        }

        // Next-period forecast caliber (ADR 0010): the October chain carries November predictions.
        Long forecastVersion = releases.monthSources(tenant, "2026-10").get("forecast_model_recompute");
        assertThat(forecastVersion).isNotNull();
        List<String> forecastRows = rows.rowsByVersion(tenant, forecastVersion, null, null);
        assertThat(forecastRows).isNotEmpty();
        JsonNode first = json.readTree(forecastRows.get(0));
        assertThat(first.get("截止月").asText()).isEqualTo("2026-10");
        assertThat(first.get("预测月").asText()).isEqualTo("2026-11");
    }
}
