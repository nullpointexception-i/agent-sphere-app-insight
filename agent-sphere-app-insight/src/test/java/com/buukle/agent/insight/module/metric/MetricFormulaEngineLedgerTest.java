package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.metric.service.MetricFormulaEngine;
import com.buukle.agent.insight.module.metric.service.MetricFormulaEngine.MetricValueProvider;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MetricFormulaEngineLedgerTest {

    private final Map<String, BigDecimal> metrics = new HashMap<>();
    private final MetricFormulaEngine engine = new MetricFormulaEngine();

    private final MetricValueProvider provider = new MetricValueProvider() {
        @Override
        public BigDecimal sum(String field) {
            return null;
        }

        @Override
        public BigDecimal metric(String code) {
            return metrics.get(code);
        }

        @Override
        public BigDecimal ledgerSum(String table, String field, String monthColumn, String filter) {
            if ("order_contribution".equals(table) && "净收入_元".equals(field)) {
                return new BigDecimal("3031659.12");
            }
            if ("order_contribution".equals(table) && "销售成本_元".equals(field)) {
                return new BigDecimal("1390409.60");
            }
            if ("period_expense".equals(table) && "金额_元".equals(field)) {
                return "dept_d03".equals(filter) ? new BigDecimal("58000") : new BigDecimal("105000");
            }
            return null;
        }

        @Override
        public BigDecimal ledgerCount(String table, String field, String monthColumn,
                                      String filter, boolean distinct) {
            return distinct ? new BigDecimal("6") : new BigDecimal("18");
        }

        @Override
        public BigDecimal ledgerMaxRatio(String table, String numField, String denField, String monthColumn) {
            return new BigDecimal("0.9772");
        }

        @Override
        public BigDecimal daysInMonth() {
            return new BigDecimal("31");
        }
    };

    @Test
    void evaluatesTableQualifiedSumAndComposite() {
        metrics.put("REV", new BigDecimal("3031659.12"));
        metrics.put("COGS", new BigDecimal("1390409.60"));
        BigDecimal gm = engine.evaluate("metric(REV) - metric(COGS)", provider);
        assertThat(gm).isEqualByComparingTo("1641249.52");
        BigDecimal rev = engine.evaluate("sum(order_contribution.净收入_元)", provider);
        assertThat(rev).isEqualByComparingTo("3031659.12");
    }

    @Test
    void evaluatesConditionalSumWithNamedFilter() {
        BigDecimal rd = engine.evaluate("sumIf(period_expense.金额_元, dept_d03)", provider);
        assertThat(rd).isEqualByComparingTo("58000");
        BigDecimal admin = engine.evaluate("sumIf(period_expense.金额_元, dept_not_d03)", provider);
        assertThat(admin).isEqualByComparingTo("105000");
    }

    @Test
    void evaluatesRatioWithHyphenatedMetricCode() {
        metrics.put("ledger-3", new BigDecimal("286590.75"));
        metrics.put("REV", new BigDecimal("3031659.12"));
        BigDecimal rate = engine.evaluate("ratio(metric(ledger-3), metric(REV))", provider);
        assertThat(rate).isEqualByComparingTo("0.094533");
    }

    @Test
    void ratioWithZeroDenominatorIsNull() {
        metrics.put("REV", BigDecimal.ZERO);
        BigDecimal rate = engine.evaluate("ratio(metric(ledger-3), metric(REV))", provider);
        assertThat(rate).isNull();
    }

    @Test
    void distinctCountAndMaxRatio() {
        assertThat(engine.evaluate("distinct(order_contribution.产品编码)", provider))
                .isEqualByComparingTo("6");
        assertThat(engine.evaluate("maxRatio(bottleneck_basis.需求小时, bottleneck_basis.可用小时)", provider))
                .isEqualByComparingTo("0.9772");
    }

    @Test
    void pendingMarkerYieldsNull() {
        assertThat(engine.evaluate("pending()", provider)).isNull();
    }
}
