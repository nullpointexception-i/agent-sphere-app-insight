package com.buukle.agent.insight.module.dataset.mapper;

import com.buukle.agent.insight.module.dataset.dto.PaidOrderRow;
import com.buukle.agent.insight.module.dataset.dto.PaidSalesGroup;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/** Only normalized, paid sales in one pinned business table and month. */
@Mapper
public interface PaidSalesMapper {
    /**
     * Single source of truth for month inclusion: rows without a business_date, or dated
     * inside the pinned as_of month. Metric summaries and ranking drilldowns must share it
     * so one result identity always covers the same fact set.
     */
    String BUSINESS_MONTH_FILTER = """
              AND (NOT jsonb_exists(data, 'business_date') OR
                   substring(data ->> 'business_date', 1, 7) = to_char(v.as_of, 'YYYY-MM'))
            """;

    String PAID_ROWS = """
            FROM insight_dataset_row r
            JOIN insight_dataset_version v ON v.id = r.dataset_version_id AND v.tenant_id = r.tenant_id
            WHERE r.tenant_id = #{tenant} AND r.dataset_version_id = #{version} AND v.as_of = #{asOf}
              AND NOT r.delete_flag AND NOT v.delete_flag AND v.status = 'PUBLISHED'
            """ + BUSINESS_MONTH_FILTER + """
              AND (NOT jsonb_exists(data, 'payment_status') OR LOWER(BTRIM(data ->> 'payment_status')) IN
                  <foreach collection="paid" item="status" open="(" separator="," close=")">#{status}</foreach>)
            """;

    @Select("""
            <script>
            SELECT COALESCE(bool_and(NULLIF(BTRIM(data ->> 'order_no'), '') IS NOT NULL
                  AND NULLIF(BTRIM(data ->> 'gross_gmv'), '') IS NOT NULL
                  AND NULLIF(BTRIM(data ->> 'refund_amount'), '') IS NOT NULL
                  AND NULLIF(BTRIM(jsonb_extract_path_text(data, #{dimension})), '') IS NOT NULL), FALSE)
            """ + PAID_ROWS + "</script>")
    boolean complete(@Param("tenant") Long tenant, @Param("version") Long version, @Param("asOf") LocalDate asOf,
                     @Param("paid") List<String> paid, @Param("dimension") String dimension);

    @Select("""
            <script>
            SELECT BTRIM(jsonb_extract_path_text(data, #{dimension})) AS key,
                   SUM((data ->> 'gross_gmv')::numeric) AS gross_gmv,
                   SUM((data ->> 'refund_amount')::numeric) AS refund_amount, COUNT(*) AS row_count
            """ + PAID_ROWS + " GROUP BY 1</script>")
    List<PaidSalesGroup> groups(@Param("tenant") Long tenant, @Param("version") Long version,
                                @Param("asOf") LocalDate asOf, @Param("paid") List<String> paid,
                                @Param("dimension") String dimension);

    @Select("""
            <script>
            SELECT r.row_no, data ->> 'order_no' AS order_no,
                   (data ->> 'gross_gmv')::numeric AS gross_gmv, (data ->> 'refund_amount')::numeric AS refund_amount
            """ + PAID_ROWS + """
              AND BTRIM(jsonb_extract_path_text(data, #{dimension})) = #{key}
            ORDER BY r.row_no, r.id
            </script>
            """)
    List<PaidOrderRow> orders(@Param("tenant") Long tenant, @Param("version") Long version,
                              @Param("asOf") LocalDate asOf, @Param("paid") List<String> paid,
                              @Param("dimension") String dimension, @Param("key") String key);
}
