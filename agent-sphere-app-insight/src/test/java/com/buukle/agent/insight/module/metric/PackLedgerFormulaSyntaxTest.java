package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.metric.service.MetricFormulaEngine;
import com.buukle.agent.insight.module.metric.service.MetricFormulaEngine.MetricValueProvider;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** Every operations-ledger formula must parse against the closed engine grammar. */
class PackLedgerFormulaSyntaxTest {

    private final MetricFormulaEngine engine = new MetricFormulaEngine();

    private final MetricValueProvider stub = new MetricValueProvider() {
        @Override
        public BigDecimal sum(String field) {
            return BigDecimal.ONE;
        }

        @Override
        public BigDecimal metric(String code) {
            return BigDecimal.ONE;
        }

        @Override
        public BigDecimal target(String code) {
            return BigDecimal.ONE;
        }

        @Override
        public BigDecimal daysInMonth() {
            return BigDecimal.valueOf(31);
        }

        @Override
        public BigDecimal ledgerSum(String t, String f, String m, String filter) {
            return BigDecimal.ONE;
        }

        @Override
        public BigDecimal ledgerCount(String t, String f, String m, String filter, boolean distinct) {
            return BigDecimal.ONE;
        }

        @Override
        public BigDecimal ledgerMaxRatio(String t, String n, String d, String m) {
            return BigDecimal.ONE;
        }

        @Override
        public BigDecimal ledgerSnapshot(String t, String f, String m) {
            return BigDecimal.ONE;
        }

        @Override
        public BigDecimal ledgerOpening(String t, String f, String m) {
            return BigDecimal.ONE;
        }

        @Override
        public BigDecimal ledgerQtd(String t, String f, String m) {
            return BigDecimal.ONE;
        }
    };

    @Test
    void allLedgerFormulasParse() {
        PackRegistry registry = new PackRegistry(new DefaultResourceLoader());
        registry.reload();
        PackManifest manifest = registry.require("operations-ledger");
        assertThat(manifest.metrics()).hasSize(68);
        for (PackManifest.Metric metric : manifest.metrics()) {
            try {
                engine.evaluate(metric.formula(), stub);
            } catch (IllegalArgumentException e) {
                throw new AssertionError("formula rejected for " + metric.code()
                        + ": " + metric.formula() + " -> " + e.getMessage(), e);
            }
        }
    }
}
