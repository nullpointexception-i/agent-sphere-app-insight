package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.metric.service.MetricFormulaEngine;
import com.buukle.agent.insight.module.metric.service.MetricFormulaEngine.MetricValueProvider;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MetricFormulaEngineTest {

    private final MetricFormulaEngine engine = new MetricFormulaEngine();
    private final MetricValueProvider provider = new MetricValueProvider() {
        @Override
        public BigDecimal sum(String field) {
            return switch (field) {
                case "net_revenue" -> BigDecimal.valueOf(100);
                case "cost_of_sales" -> BigDecimal.valueOf(60);
                case "on_time" -> BigDecimal.valueOf(9);
                case "delivered" -> BigDecimal.valueOf(10);
                case "a" -> BigDecimal.valueOf(2);
                case "b" -> BigDecimal.valueOf(3);
                default -> BigDecimal.ZERO;
            };
        }

        @Override
        public BigDecimal metric(String code) {
            return "REV".equals(code) ? BigDecimal.valueOf(100) : BigDecimal.ZERO;
        }
    };

    @Test
    void evaluatesSumAndArithmetic() {
        assertEquals(0, engine.evaluate("sum(net_revenue) - sum(cost_of_sales)", provider)
                .compareTo(BigDecimal.valueOf(40)));
        assertEquals(0, engine.evaluate("sum(a) + sum(b) * 2", provider)
                .compareTo(BigDecimal.valueOf(8)));
    }

    @Test
    void evaluatesRatioAndNestedMetric() {
        assertEquals(0, engine.evaluate("ratio(sum(on_time), sum(delivered))", provider)
                .compareTo(BigDecimal.valueOf(0.9)));
        assertEquals(0, engine.evaluate(
                        "ratio(metric(REV) - sum(cost_of_sales), metric(REV))", provider)
                .compareTo(BigDecimal.valueOf(0.4)));
    }

    @Test
    void returnsNullForZeroDenominator() {
        assertNull(engine.evaluate("ratio(sum(a), sum(missing))", provider));
    }

    @Test
    void rejectsUnknownFunction() {
        assertThrows(IllegalArgumentException.class,
                () -> engine.evaluate("sql(net_revenue)", provider));
    }
}
