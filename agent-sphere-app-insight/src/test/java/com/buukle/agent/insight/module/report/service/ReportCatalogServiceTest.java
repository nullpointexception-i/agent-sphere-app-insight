package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.report.dto.ReportCatalogVO;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** Guards the pack-driven report catalog (ticket 02). */
class ReportCatalogServiceTest {

    private ReportCatalogService service;
    private PackManifest manifest;

    @BeforeEach
    void setUp() {
        PackRegistry registry = new PackRegistry(new DefaultResourceLoader());
        registry.load();
        manifest = registry.require("operations-ledger");
        service = new ReportCatalogService(registry);
    }

    @Test
    void listsSixteenPerspectivesAllEnabled() {
        ReportCatalogVO catalog = service.catalog();
        assertThat(catalog.perspectives()).hasSize(16);
        assertThat(catalog.perspectives().stream().filter(ReportCatalogVO.Perspective::enabled))
                .hasSize(16);
        ReportCatalogVO.Perspective enterprise = catalog.perspectives().stream()
                .filter(p -> "dept_D00".equals(p.code())).findFirst().orElseThrow();
        assertThat(enterprise.scope()).isEqualTo("ALL");
        assertThat(enterprise.chapters()).hasSize(6);
        assertThat(enterprise.chapters().stream().map(ReportCatalogVO.Chapter::componentKey))
                .containsExactly("dept-1", "dept-2", "dept-3", "dept-4", "dept-5", "dept-6");
        assertThat(enterprise.chapters().stream().map(ReportCatalogVO.Chapter::shortTitle))
                .containsExactly("经营总览", "利润与收入", "收入与目标", "协同核实", "资金与措施", "上月复盘");
    }

    @Test
    void parameterizesDepartmentChaptersAndCashVariant() {
        ReportCatalogVO.Perspective warehouse = service.catalog().perspectives().stream()
                .filter(p -> "dept_D09".equals(p.code())).findFirst().orElseThrow();
        assertThat(warehouse.scope()).isEqualTo("DEPT");
        assertThat(warehouse.chapters().get(0).params().get("focusFact")).isEqualTo("d09_inv_snapshot");
        assertThat(warehouse.chapters().get(4).params().get("cash")).isEmpty();
        ReportCatalogVO.Perspective finance = service.catalog().perspectives().stream()
                .filter(p -> "dept_D10".equals(p.code())).findFirst().orElseThrow();
        assertThat(finance.chapters().get(4).params().get("cash")).isEqualTo("13w");
        assertThat(service.template("dept_D01").isEnabled()).isTrue();
        assertThat(service.template("dept_D06").isEnabled()).isTrue();
        assertThat(service.template("sector_sales").isEnabled()).isTrue();
        assertThat(service.template("dept_D01").chapters().stream()
                .map(PackManifest.ReportChapter::componentKey))
                .containsExactly("sales-overview", "sales-products", "sales-margin", "sales-expense",
                        "sales-ar", "sales-inventory", "sales-forecast", "sales-plan");
        assertThat(service.template("dept_D06").chapters().stream()
                .map(PackManifest.ReportChapter::componentKey))
                .containsExactly("mfg-overview", "mfg-production", "mfg-margin", "mfg-quality",
                        "mfg-actions");
        assertThat(service.template("unknown")).isNull();
    }

    @Test
    void chapterMetricDependenciesExistInPackAndFactsBindLandedTables() {
        Set<String> metricCodes = manifest.metrics().stream()
                .map(PackManifest.Metric::code).collect(Collectors.toSet());
        Set<String> objectTypes = manifest.datasets().stream()
                .map(PackManifest.DatasetBinding::objectType).collect(Collectors.toSet());
        for (PackManifest.ReportTemplate template : manifest.reportTemplates()) {
            for (PackManifest.ReportChapter chapter : template.chapters()) {
                assertThat(metricCodes).containsAll(chapter.metricCodes());
                assertThat(chapter.componentKey()).isNotBlank();
            }
        }
        assertThat(manifest.reportFacts()).hasSize(17);
        for (PackManifest.ReportFact fact : manifest.reportFacts()) {
            assertThat(objectTypes).as(fact.code()).contains(fact.objectType());
            assertThat(fact.agg()).isNotNull();
            assertThat(fact.fieldA()).isNotBlank();
        }
        List<String> factPerspectives = manifest.reportFacts().stream()
                .map(PackManifest.ReportFact::perspective).distinct().toList();
        assertThat(factPerspectives).allMatch(p -> service.template(p) != null);
    }
}
