package com.buukle.agent.insight.pack;

import com.buukle.agent.insight.module.metric.service.MetricFormulaEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackRegistryTest {

    private PackRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new PackRegistry(new DefaultResourceLoader());
        registry.load();
    }

    @Test
    void loadsManufacturingManifest() {
        PackManifest manifest = registry.require("manufacturing");

        assertEquals("1.0.0", manifest.version());
        assertEquals(14, manifest.metrics().size());
        assertEquals(9, manifest.rules().size());
        assertTrue(manifest.pages().size() >= 24);
        assertTrue(manifest.metrics().stream()
                .noneMatch(metric -> "REV".equals(metric.code())));
        assertNotNull(manifest.rules().stream()
                .filter(rule -> "D01".equals(rule.code()))
                .findFirst()
                .orElse(null));
    }

    @Test
    void manufacturingManifestContainsOnlyCurrentMetricsInItsPublicCatalog() {
        var manifest = registry.require("manufacturing");
        var chapter = manifest.reportChapters().stream().filter(item -> "METRICS".equals(item.code()))
                .findFirst().orElseThrow();

        assertThat(manifest.metrics().stream().map(PackManifest.Metric::code))
                .containsExactlyInAnyOrder(
                        "SALES_REVENUE", "DIRECT_COST", "GROSS_MARGIN", "VARIABLE_COST",
                        "EXPENSE_RATE", "OPERATING_PROFIT", "AOV", "REFUND_RATE", "REPURCHASE_RATE",
                        "INVENTORY_TURNOVER_DAYS", "PICKING_ACCURACY", "SKU_AVG_CONTRIBUTION",
                        "SALES_REVENUE_ATTAINMENT", "OPERATING_PROFIT_ATTAINMENT");
        assertThat(chapter.metricCodes()).containsExactly(
                "SALES_REVENUE", "DIRECT_COST", "GROSS_MARGIN", "VARIABLE_COST",
                "EXPENSE_RATE", "OPERATING_PROFIT", "AOV", "REFUND_RATE", "REPURCHASE_RATE",
                "INVENTORY_TURNOVER_DAYS", "PICKING_ACCURACY", "SKU_AVG_CONTRIBUTION",
                "SALES_REVENUE_ATTAINMENT", "OPERATING_PROFIT_ATTAINMENT");
    }

    @Test
    void registeredSalesFormulasUseThePaidInputsAndAreAvailableToTheMetricsChapter() {
        var manifest = registry.require("manufacturing");
        var engine = new MetricFormulaEngine();
        var sales = new MetricFormulaEngine.MetricValueProvider() {
            public BigDecimal sum(String field) { return null; }
            public BigDecimal metric(String code) { return null; }
            public BigDecimal countRepeatBuyers() { return BigDecimal.valueOf(2); }
            public BigDecimal countDistinctPaid(String field) {
                return Map.of("user_id", BigDecimal.valueOf(8), "product_code", BigDecimal.valueOf(7)).get(field);
            }
            public BigDecimal sumPaid(String field) {
                return Map.of("gross_gmv", BigDecimal.valueOf(71890), "refund_amount", BigDecimal.valueOf(2500))
                        .get(field);
            }
        };
        var chapter = manifest.reportChapters().stream().filter(item -> "METRICS".equals(item.code()))
                .findFirst().orElseThrow();
        Map.of("REPURCHASE_RATE", "0.25", "SKU_AVG_CONTRIBUTION", "9912.86").forEach((code, expected) -> {
            var definition = manifest.metrics().stream().filter(item -> code.equals(item.code()))
                    .findFirst().orElseThrow();
            assertThat(engine.evaluate(definition.formula(), sales)).isEqualByComparingTo(expected);
            assertThat(chapter.metricCodes()).contains(code);
        });
    }

    @Test
    void loadsRetailSmokePackWithoutCoreChanges() {
        PackManifest manifest = registry.require("retail");

        assertEquals("retail", manifest.code());
        assertEquals(1, manifest.rules().size());
        assertEquals(3, manifest.metrics().size());
        assertTrue(manifest.pages().stream()
                .anyMatch(page -> "retail_home".equals(page.key())));
    }

    @Test
    void ledgerLibraryClassificationMatchesTheApprovedDemoCatalog() {
        PackManifest manifest = registry.require("operations-ledger");
        List<String> categories = List.of("销售与订单", "盈利与成本", "生产与效率", "采购与供应",
                "质量管理", "库存与交付", "资金与回款", "研发与创新", "信息化");
        Set<String> departments = Set.of("D00", "D01", "D02", "D03", "D04", "D05", "D06",
                "D07", "D08", "D09", "D10", "D11", "D12");

        // 缺料等待工时 is a procurement concern in the demo library, not production.
        PackManifest.Metric waitHours = manifest.metrics().stream()
                .filter(metric -> "WAIT_HOURS".equals(metric.code()))
                .findFirst().orElseThrow();
        assertThat(waitHours.tags().get(0)).isEqualTo("采购与供应");
        assertThat(waitHours.department()).isEqualTo("D06");

        // Every library metric carries one responsibility department and one business category.
        assertThat(manifest.metrics()).allSatisfy(metric -> {
            assertThat(departments).contains(metric.department());
            assertThat(categories).contains(metric.tags().get(0));
        });
        assertThat(manifest.metrics().stream().map(metric -> metric.tags().get(0)).distinct())
                .containsExactlyInAnyOrderElementsOf(categories);
    }
}
