package com.buukle.agent.insight.module.dataset;

import com.buukle.agent.insight.module.dataset.mapper.MonthlySourceMapper;
import com.buukle.agent.insight.module.dataset.mapper.MonthlySourceSql;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression for ST-1: the required-field OR list and the per-entity counts must come
 * from one definition. Expected counts are the known-good values reviewed in the
 * original hand-written SQL, not recomputed from the generator.
 */
class MonthlySourceSqlTest {

    private static final Map<String, Integer> EXPECTED_COUNTS = Map.of(
            "sales", 5, "cost", 4, "expense", 3, "after_sales", 1,
            "inventory", 2, "picking", 2, "budget", 2);

    @Test
    void keepsTheReviewedRequiredFieldCountPerEntity() {
        String sql = MonthlySourceSql.candidates();
        for (Map.Entry<String, Integer> expected : EXPECTED_COUNTS.entrySet()) {
            assertTrue(sql.contains("WHEN '" + expected.getKey() + "' THEN " + expected.getValue()),
                    "required-field count drifted for " + expected.getKey());
        }
    }

    @Test
    void everyEntityCountMatchesItsOwnFieldConditions() {
        String sql = MonthlySourceSql.candidates().replaceAll("\\s+", " ");
        for (Map.Entry<String, Integer> expected : EXPECTED_COUNTS.entrySet()) {
            String entity = expected.getKey();
            Matcher group = Pattern.compile(
                    "\\(d\\.entity = '" + entity + "' AND \\((.*?)\\)\\)(?= OR|\\)\\)|$)")
                    .matcher(sql);
            assertTrue(group.find(), "missing field conditions for " + entity);
            int fields = group.group(1).split("m\\.semantic_field", -1).length - 1;
            assertEquals(expected.getValue().intValue(), fields,
                    "OR field list and CASE count disagree for " + entity);
            Matcher count = Pattern.compile("WHEN '" + entity + "' THEN (\\d+)").matcher(sql);
            assertTrue(count.find(), "missing CASE branch for " + entity);
            assertEquals(fields, Integer.parseInt(count.group(1)),
                    "generated CASE count must equal the generated field list for " + entity);
        }
    }

    @Test
    void bindsAsAMyBatisStatementWithTenantAndMonthParameters() {
        Configuration configuration = new Configuration();
        configuration.addMapper(MonthlySourceMapper.class);
        Map<String, Object> params = new HashMap<>();
        params.put("tenant", 9L);
        params.put("asOf", LocalDate.parse("2026-10-01"));
        String sql = configuration.getMappedStatement(MonthlySourceMapper.class.getName() + ".candidates")
                .getBoundSql(params).getSql();
        assertTrue(sql.contains("WITH candidates AS"));
        assertTrue(sql.contains("CASE d.entity WHEN 'sales' THEN 5"));
        assertTrue(sql.contains("fact ON fact.rows = c.row_count AND fact.complete = c.row_count"));
    }

    @Test
    void keepsTheReviewedRequiredFieldsAndConstraints() {
        String sql = MonthlySourceSql.candidates();
        for (String field : new String[]{
                "product_code", "order_no", "user_id", "gross_gmv", "refund_amount",
                "material_cost", "labor_cost", "manufacturing_overhead",
                "expense_subject", "expense_type", "expense_amount", "after_sales_fee",
                "opening_inventory", "closing_inventory", "picking_lines", "picking_error_lines",
                "budget_metric", "budget_target"}) {
            assertTrue(sql.contains("m.semantic_field = '" + field + "'"),
                    "required field missing from the candidate query: " + field);
        }
        assertTrue(sql.contains("m.unit = 'CNY' AND m.semantic_field = 'gross_gmv'"));
        assertTrue(sql.contains("m.data_type = 'NUMBER' AND m.semantic_field = 'picking_lines'"));
    }
}
