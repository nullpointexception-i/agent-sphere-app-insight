package com.buukle.agent.insight.it;

import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.module.datasource.service.LedgerWorkbookImportService;
import com.buukle.agent.insight.module.metric.dto.LedgerLibraryItem;
import com.buukle.agent.insight.module.metric.dto.LedgerOverviewVO;
import com.buukle.agent.insight.module.metric.service.LedgerComputeService;
import com.buukle.agent.insight.module.metric.service.LedgerDrillService;
import com.buukle.agent.insight.module.metric.service.LedgerLibraryService;
import com.buukle.agent.insight.module.metric.service.LedgerOverviewService;
import com.buukle.agent.insight.module.metric.service.LedgerTopicService;
import com.buukle.agent.insight.module.metric.dto.LedgerTopicVO;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** Full ledger chain against the real database: import -> publish -> compute -> anchors. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"spring.ai.mcp.server.enabled=false"})
@EnabledIfEnvironmentVariable(named = "INSIGHT_IT", matches = "true")
@Transactional
class LedgerE2EIT {

    private static final long TENANT = 999990L;
    private static final long USER = 9999901L;
    private static final String PERIOD = "2026-10";

    @Autowired private LedgerWorkbookImportService imports;
    @Autowired private LedgerReleaseService releases;
    @Autowired private LedgerComputeService compute;
    @Autowired private LedgerOverviewService overview;
    @Autowired private LedgerLibraryService library;
    @Autowired private LedgerDrillService drills;
    @Autowired private LedgerTopicService topicService;

    @Test
    void importsPublishesComputesAndMatchesLedgerAnchors() throws Exception {
        String path = System.getProperty("ledger.workbook");
        Assumptions.assumeTrue(path != null && Files.exists(Path.of(path)),
                "set -Dledger.workbook to run the ledger E2E");
        byte[] content = Files.readAllBytes(Path.of(path));

        var imported = imports.importBytes(content, "ledger.xlsx", TENANT, USER, "e2e");
        assertThat(imported.tablesImported()).isGreaterThanOrEqualTo(40);

        releases.publish(TENANT, PERIOD, USER, "e2e");
        compute.compute(TENANT, PERIOD, USER, "e2e");

        LedgerOverviewVO board = overview.overview(TENANT, PERIOD);
        Map<String, LedgerOverviewVO.Card> cards = board.core().stream()
                .collect(Collectors.toMap(LedgerOverviewVO.Card::code, Function.identity()));
        assertThat(cards.get("REV").value()).isEqualByComparingTo("3031659.12");
        assertThat(cards.get("OP").value()).isEqualByComparingTo("1191658.77");
        assertThat(cards.get("PAID").value()).isEqualByComparingTo("1461082");
        assertThat(cards.get("AR_OVERDUE").value()).isEqualByComparingTo("2770631.5");
        assertThat(cards.get("AR_OVERDUE").highRisk()).isTrue();
        assertThat(cards.get("DUE_LINE_OTIF").value()).isCloseTo(new BigDecimal("0.833333"),
                org.assertj.core.data.Offset.offset(new BigDecimal("0.0001")));

        List<LedgerLibraryItem> items = library.library(TENANT, USER, PERIOD, null, null, null, "all");
        assertThat(items).hasSize(68);
        Map<String, LedgerLibraryItem> byCode = items.stream()
                .collect(Collectors.toMap(LedgerLibraryItem::code, Function.identity()));
        assertThat(byCode.get("COGS").value()).isEqualByComparingTo("1390409.60");
        assertThat(byCode.get("GM").value()).isEqualByComparingTo("1641249.52");
        assertThat(byCode.get("ledger-6").value()).isCloseTo(new BigDecimal("168425.51"),
                org.assertj.core.data.Offset.offset(new BigDecimal("0.01")));
        assertThat(byCode.get("REWORK_LABOR").value()).isEqualByComparingTo("972");
        assertThat(byCode.get("REV").targetStatus()).isEqualTo("UNMET");

        List<LedgerTopicVO> topics = topicService.topics(TENANT, PERIOD);
        assertThat(topics).hasSize(8);
        LedgerTopicVO profit = topics.stream().filter(t -> t.key().equals("profit")).findFirst().orElseThrow();
        LedgerTopicVO.Chart waterfall = profit.charts().stream().filter(c -> c.type().equals("waterfall")).findFirst().orElseThrow();
        assertThat(waterfall.bridge()).hasSize(8);
        assertThat(waterfall.bridge().get(0).label()).isEqualTo("上期毛利");
        assertThat(waterfall.bridge().get(7).label()).isEqualTo("本期毛利");
        LedgerTopicVO.Chart heatmap = profit.charts().stream().filter(c -> c.type().equals("heatmap")).findFirst().orElseThrow();
        assertThat(heatmap.matrix()).isNotEmpty();
        LedgerTopicVO sales = topics.stream().filter(t -> t.key().equals("sales")).findFirst().orElseThrow();
        assertThat(sales.charts()).anyMatch(c -> c.type().equals("donut") && !c.groups().isEmpty());
        assertThat(sales.charts()).anyMatch(c -> c.type().equals("dualbar"));

        var drill = drills.drill(TENANT, "gm-cur", PERIOD);
        assertThat(drill.rowCount()).isGreaterThan(0);
        assertThat(drill.columns()).contains("净收入_元");

        var ucP001 = drills.drill(TENANT, "uc-P001", PERIOD);
        assertThat(ucP001.rowCount()).isGreaterThan(0);
        assertThat(ucP001.rows()).allMatch(r -> "P001".equals(r.get("产品编码")));
        var oeeEq01 = drills.drill(TENANT, "oee-EQ01", PERIOD);
        assertThat(oeeEq01.rowCount()).isGreaterThan(0);
        assertThat(oeeEq01.rows()).allMatch(r -> "EQ01".equals(r.get("设备编码")));

        // Customer-dimension contrib chart and drills (order-contribution joined to sales-order customer).
        LedgerTopicVO.Chart contrib = profit.charts().stream()
                .filter(c -> c.type().equals("contrib")).findFirst().orElseThrow();
        assertThat(contrib.contrib()).hasSize(3);
        assertThat(contrib.contrib()).allMatch(r -> r.contribution() != null && r.margin() != null);
        var c1 = drills.drill(TENANT, "contrib-C001", PERIOD);
        var c2 = drills.drill(TENANT, "contrib-C002", PERIOD);
        var c3 = drills.drill(TENANT, "contrib-C003", PERIOD);
        assertThat(c1.rowCount()).isGreaterThan(0);
        assertThat(c2.rowCount()).isGreaterThan(0);
        assertThat(c3.rowCount()).isGreaterThan(0);
        // The three customer drills partition the month's contribution rows.
        assertThat(c1.rowCount() + c2.rowCount() + c3.rowCount()).isEqualTo(18);

        // Heatmap cell drill: product filter plus joined customer filter, two periods.
        var hmP1C1 = drills.drill(TENANT, "hm-P001-C001", PERIOD);
        assertThat(hmP1C1.rowCount()).isGreaterThan(0);
        assertThat(hmP1C1.rows()).allMatch(r -> "P001".equals(r.get("产品编码")));
        var hmP1C2 = drills.drill(TENANT, "hm-P001-C002", PERIOD);
        assertThat(hmP1C2.rowCount()).isGreaterThan(0);
        java.util.Set<String> c1Lines = new java.util.HashSet<>();
        hmP1C1.rows().forEach(r -> c1Lines.add(r.get("订单行编码")));
        // Different customers must yield disjoint order lines for the same product.
        assertThat(hmP1C2.rows()).noneMatch(r -> c1Lines.contains(r.get("订单行编码")));
    }
}
