package com.buukle.agent.insight.module.dataset;

import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.mapper.PaidSalesMapper;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression for SP-1: a published sales version may contain cross-month rows.
 * The metric summary and the ranking drilldown must issue the same month
 * inclusion rule, so one result identity always shares the same fact set.
 *
 * <p>Verified at the emitted-SQL seam (MyBatis BoundSql) because unit tests run
 * without PostgreSQL; the shared predicate text is the contract both mappers
 * must carry.</p>
 */
class PaidSalesMonthFilterTest {

    /** Known-good inclusion rule taken from the ranking side (spec: pinned as_of month). */
    private static final String MONTH_PREDICATE =
            "(NOT jsonb_exists(data, 'business_date') OR "
                    + "substring(data ->> 'business_date', 1, 7) = to_char(v.as_of, 'YYYY-MM'))";

    private final Configuration configuration = new Configuration();

    PaidSalesMonthFilterTest() {
        configuration.addMapper(PaidSalesMapper.class);
        configuration.addMapper(DatasetRowMapper.class);
    }

    @Test
    void metricSummaryAndRankingShareTheSameBusinessMonthInclusionRule() {
        String rankingSql = normalized(boundSql(PaidSalesMapper.class.getName() + ".groups",
                rankingParams()));
        String metricSql = normalized(boundSql(DatasetRowMapper.class.getName() + ".paidSales",
                metricParams()));

        assertTrue(rankingSql.contains(MONTH_PREDICATE),
                "ranking rows must stay pinned to the as_of month");
        assertTrue(metricSql.contains(MONTH_PREDICATE),
                "metric summary must exclude cross-month rows exactly like the ranking side");
    }

    private String boundSql(String statement, Map<String, Object> params) {
        return configuration.getMappedStatement(statement).getBoundSql(params).getSql();
    }

    private static Map<String, Object> rankingParams() {
        Map<String, Object> params = new HashMap<>();
        params.put("tenant", 9L);
        params.put("version", 1L);
        params.put("asOf", LocalDate.parse("2026-10-01"));
        params.put("paid", List.of("paid"));
        params.put("dimension", "product_code");
        return params;
    }

    private static Map<String, Object> metricParams() {
        Map<String, Object> params = new HashMap<>();
        params.put("tenantId", 9L);
        params.put("versionId", 1L);
        params.put("asOf", LocalDate.parse("2026-10-01"));
        Map<String, String> columns = new HashMap<>();
        columns.put("order_no", "order_no");
        columns.put("user_id", "user_id");
        columns.put("product_code", "product_code");
        columns.put("gross_gmv", "gross_gmv");
        columns.put("refund_amount", "refund_amount");
        columns.put("payment_status", "payment_status");
        params.put("columns", columns);
        params.put("paidStatuses", List.of("paid"));
        params.put("minimumOrders", 2);
        params.put("amountPattern", "^[+-]?([0-9]+([.][0-9]*)?|[.][0-9]+)$");
        return params;
    }

    private static String normalized(String sql) {
        return sql.replaceAll("\\s+", " ");
    }
}
