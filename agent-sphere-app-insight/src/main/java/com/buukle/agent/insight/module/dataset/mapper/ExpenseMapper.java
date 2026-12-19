package com.buukle.agent.insight.module.dataset.mapper;

import com.buukle.agent.insight.module.dataset.dto.ExpenseRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Read each confirmed ledger separately. Service tickets never contribute to booked expenses. */
@Mapper
public interface ExpenseMapper {
    String LEDGER = """
            FROM insight_dataset_row r
            JOIN insight_dataset_version v ON v.tenant_id = r.tenant_id AND v.id = r.dataset_version_id
            JOIN insight_dataset d ON d.tenant_id = v.tenant_id AND d.id = v.dataset_id
            WHERE r.tenant_id = #{tenant} AND v.id = #{version} AND v.as_of = #{asOf}
              AND v.status = 'PUBLISHED' AND d.entity = #{table} AND d.entity IN ('expense', 'after_sales')
              AND NOT r.delete_flag AND NOT v.delete_flag AND NOT d.delete_flag
            """;
    String CATEGORY = "CASE d.entity WHEN 'expense' THEN r.data ->> 'expense_category' ELSE 'after_sales_fee' END";
    String AMOUNT = "(CASE d.entity WHEN 'expense' THEN r.data ->> 'expense_amount' ELSE r.data ->> 'after_sales_fee' END)::numeric";

    record Total(String category, long rowCount, BigDecimal amount) {}

    @Select("SELECT category, count(*) AS row_count, CASE WHEN count(amount) = count(*) THEN sum(amount) END AS amount "
            + "FROM (SELECT " + CATEGORY + " AS category, " + AMOUNT + " AS amount " + LEDGER + ") items GROUP BY category")
    List<Total> totals(@Param("tenant") Long tenant, @Param("version") Long version,
                       @Param("asOf") LocalDate asOf, @Param("table") String table);

    @Select("SELECT r.row_no, r.data ->> 'expense_subject' AS subject, r.data ->> 'expense_type' AS type, "
            + AMOUNT + " AS amount, r.data ->> 'service_no' AS service_no " + LEDGER
            + " AND " + CATEGORY + " = #{component} ORDER BY r.row_no, r.id LIMIT #{size} OFFSET #{offset}")
    List<ExpenseRow> rows(@Param("tenant") Long tenant, @Param("version") Long version, @Param("asOf") LocalDate asOf,
                          @Param("table") String table, @Param("component") String component,
                          @Param("offset") long offset, @Param("size") int size);
}
