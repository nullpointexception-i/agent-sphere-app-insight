package com.buukle.agent.insight.module.dataset.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.buukle.agent.insight.module.dataset.dto.FindingCandidate;
import com.buukle.agent.insight.module.dataset.dto.BudgetTargetRow;
import com.buukle.agent.insight.module.dataset.dto.PaidSalesSummary;
import com.buukle.agent.insight.module.dataset.entity.DatasetRow;
import com.buukle.agent.insight.module.metric.dto.MetricBreakdownVO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Mapper
public interface DatasetRowMapper extends BaseMapper<DatasetRow> {

    /**
     * Inserts one batch of imported rows.
     *
     * <p>Kept as an explicit statement because MyBatis-Plus has no portable batch insert
     * and the JSON document needs the jsonb type handler.</p>
     */
    @Insert("""
            <script>
            INSERT INTO insight_dataset_row (tenant_id, dataset_version_id, row_no, data)
            VALUES
            <foreach collection="rows" item="row" separator=",">
                (#{row.tenantId}, #{row.datasetVersionId}, #{row.rowNo},
                 #{row.data,typeHandler=com.buukle.agent.insight.infra.persistence.JsonbTypeHandler})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("rows") List<DatasetRow> rows);

    /** Sums one JSONB numeric field across a dataset version. */
    @Select("""
            SELECT COALESCE(SUM(CAST(NULLIF(jsonb_extract_path_text(data, #{field}), '') AS numeric)), 0)
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
            """)
    BigDecimal sumField(@Param("field") String field, @Param("versionId") Long versionId);

    /** Reads the reviewed target rows from one budget source version. */
    @Select("""
            SELECT data ->> 'budget_metric' AS metric,
                   CAST(NULLIF(data ->> 'budget_target', '') AS numeric) AS target
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
            ORDER BY row_no
            """)
    List<BudgetTargetRow> budgetTargets(@Param("versionId") Long versionId);

    /** Selects rows whose amount field is negative, for rules D01/D02. */
    @Select("""
            SELECT row_no AS rowNo,
                   CASE WHEN #{orderField,jdbcType=VARCHAR} IS NULL THEN NULL
                        ELSE jsonb_extract_path_text(data, #{orderField,jdbcType=VARCHAR})
                   END AS objectKey,
                   CAST(jsonb_extract_path_text(data, #{amountField,jdbcType=VARCHAR}) AS numeric) AS amount
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
              AND jsonb_extract_path_text(data, #{amountField,jdbcType=VARCHAR}) IS NOT NULL
              AND CAST(jsonb_extract_path_text(data, #{amountField,jdbcType=VARCHAR}) AS numeric) < 0
            ORDER BY row_no
            LIMIT #{limit}
            """)
    List<FindingCandidate> selectNegative(@Param("amountField") String amountField,
                                          @Param("orderField") String orderField,
                                          @Param("versionId") Long versionId,
                                          @Param("limit") int limit);

    /** Selects rows with a positive amount and a positive flag, for rule D06. */
    @Select("""
            SELECT row_no AS rowNo,
                   CASE WHEN #{orderField,jdbcType=VARCHAR} IS NULL THEN NULL
                        ELSE jsonb_extract_path_text(data, #{orderField,jdbcType=VARCHAR})
                   END AS objectKey,
                   CAST(jsonb_extract_path_text(data, #{amountField,jdbcType=VARCHAR}) AS numeric) AS amount
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
              AND CAST(jsonb_extract_path_text(data, #{amountField,jdbcType=VARCHAR}) AS numeric) > 0
              AND CAST(jsonb_extract_path_text(data, #{flagField,jdbcType=VARCHAR}) AS numeric) > 0
            ORDER BY row_no
            LIMIT #{limit}
            """)
    List<FindingCandidate> selectPositiveWithFlag(@Param("amountField") String amountField,
                                                  @Param("flagField") String flagField,
                                                  @Param("orderField") String orderField,
                                                  @Param("versionId") Long versionId,
                                                  @Param("limit") int limit);

    /** Selects rows with a positive amount and a text flag matching a LIKE pattern. */
    @Select("""
            SELECT row_no AS rowNo,
                   CASE WHEN #{orderField,jdbcType=VARCHAR} IS NULL THEN NULL
                        ELSE jsonb_extract_path_text(data, #{orderField,jdbcType=VARCHAR})
                   END AS objectKey,
                   CAST(jsonb_extract_path_text(data, #{amountField,jdbcType=VARCHAR}) AS numeric) AS amount
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
              AND CAST(jsonb_extract_path_text(data, #{amountField,jdbcType=VARCHAR}) AS numeric) > 0
              AND jsonb_extract_path_text(data, #{flagField,jdbcType=VARCHAR}) LIKE #{flagPattern}
            ORDER BY row_no
            LIMIT #{limit}
            """)
    List<FindingCandidate> selectPositiveWithTextFlagLike(
            @Param("amountField") String amountField,
            @Param("flagField") String flagField,
            @Param("flagPattern") String flagPattern,
            @Param("orderField") String orderField,
            @Param("versionId") Long versionId,
            @Param("limit") int limit);

    /** Sums one JSONB numeric field grouped by another field. */
    @Select("""
            SELECT COALESCE(NULLIF(jsonb_extract_path_text(data, #{groupField}), ''), 'unknown') AS objectKey,
                   COALESCE(SUM(CAST(NULLIF(jsonb_extract_path_text(data, #{field}), '') AS numeric)), 0) AS numerator,
                   NULL::numeric AS denominator
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
            GROUP BY objectKey
            ORDER BY numerator DESC
            LIMIT #{limit}
            """)
    List<MetricBreakdownVO.Row> groupedSum(@Param("field") String field,
                                           @Param("groupField") String groupField,
                                           @Param("versionId") Long versionId,
                                           @Param("limit") int limit);

    /** Sums numerator and denominator fields grouped by another field. */
    @Select("""
            SELECT COALESCE(NULLIF(jsonb_extract_path_text(data, #{groupField}), ''), 'unknown') AS objectKey,
                   COALESCE(SUM(CAST(NULLIF(jsonb_extract_path_text(data, #{numeratorField}), '') AS numeric)), 0) AS numerator,
                   COALESCE(SUM(CAST(NULLIF(jsonb_extract_path_text(data, #{denominatorField}), '') AS numeric)), 0) AS denominator
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
            GROUP BY objectKey
            ORDER BY numerator DESC
            LIMIT #{limit}
            """)
    List<MetricBreakdownVO.Row> groupedRatio(@Param("numeratorField") String numeratorField,
                                             @Param("denominatorField") String denominatorField,
                                             @Param("groupField") String groupField,
                                             @Param("versionId") Long versionId,
                                             @Param("limit") int limit);

    /** Sums one JSONB numeric field where another numeric field is greater than a threshold. */
    @Select("""
            SELECT COALESCE(SUM(CAST(NULLIF(jsonb_extract_path_text(data, #{field}), '') AS numeric)), 0)
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
              AND CAST(NULLIF(jsonb_extract_path_text(data, #{flagField}), '') AS numeric) > #{threshold}
            """)
    BigDecimal sumWherePositive(@Param("field") String field,
                                @Param("flagField") String flagField,
                                @Param("threshold") BigDecimal threshold,
                                @Param("versionId") Long versionId);

    /** Total rows in one dataset version. */
    @Select("""
            SELECT COUNT(*)
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
            """)
    long countRows(@Param("versionId") Long versionId);

    /** Counts distinct non-blank values in one JSONB field across a dataset version. */
    @Select("""
            SELECT COUNT(DISTINCT NULLIF(jsonb_extract_path_text(data, #{field,jdbcType=VARCHAR}), ''))
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
            """)
    long countDistinct(@Param("field") String field, @Param("versionId") Long versionId);

    /** Sums one numeric field over rows whose payment status is paid. */
    @Select("""
            <script>
            SELECT COALESCE(SUM(CASE WHEN LOWER(BTRIM(jsonb_extract_path_text(data,
                #{paymentField,jdbcType=VARCHAR}))) IN
                <foreach collection="paidStatuses" item="status" open="(" separator="," close=")">
                    #{status}
                </foreach>
                THEN CAST(NULLIF(jsonb_extract_path_text(data, #{field,jdbcType=VARCHAR}), '') AS numeric)
                ELSE 0 END), 0)
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
            </script>
            """)
    BigDecimal sumPaidField(@Param("field") String field,
                            @Param("paymentField") String paymentField,
                            @Param("paidStatuses") List<String> paidStatuses,
                            @Param("versionId") Long versionId);

    /** Counts distinct keys over rows whose payment status is paid. */
    @Select("""
            <script>
            SELECT COUNT(DISTINCT CASE WHEN LOWER(BTRIM(jsonb_extract_path_text(data,
                #{paymentField,jdbcType=VARCHAR}))) IN
                <foreach collection="paidStatuses" item="status" open="(" separator="," close=")">
                    #{status}
                </foreach>
                THEN NULLIF(jsonb_extract_path_text(data, #{field,jdbcType=VARCHAR}), '') END)
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
            </script>
            """)
    long countDistinctPaid(@Param("field") String field,
                           @Param("paymentField") String paymentField,
                           @Param("paidStatuses") List<String> paidStatuses,
                           @Param("versionId") Long versionId);

    /** Count distinct payments per buyer before testing the repeat threshold, never per line. */
    @Select("""
            <script>
            WITH lines AS (
                SELECT NULLIF(BTRIM(r.data ->> CAST(#{columns.order_no} AS text)), '') AS order_no,
                       NULLIF(BTRIM(r.data ->> CAST(#{columns.user_id} AS text)), '') AS buyer,
                       NULLIF(BTRIM(r.data ->> CAST(#{columns.product_code} AS text)), '') AS sku,
                       NULLIF(BTRIM(r.data ->> CAST(#{columns.gross_gmv} AS text)), '') AS gross,
                       NULLIF(BTRIM(r.data ->> CAST(#{columns.refund_amount} AS text)), '') AS refund
                FROM insight_dataset_row r
                JOIN insight_dataset_version v ON v.id = r.dataset_version_id AND v.tenant_id = r.tenant_id
                WHERE r.tenant_id = #{tenantId} AND v.id = #{versionId} AND v.as_of = #{asOf}
                  AND NOT r.delete_flag AND NOT v.delete_flag
            """ + PaidSalesMapper.BUSINESS_MONTH_FILTER + """
                <if test="columns.payment_status != null">
                  AND LOWER(BTRIM(r.data ->> #{columns.payment_status})) IN
                  <foreach collection="paidStatuses" item="status" open="(" separator="," close=")">
                      #{status}
                  </foreach>
                </if>
            ), paid AS (
                SELECT order_no, buyer, sku,
                       CASE WHEN gross ~ #{amountPattern} THEN gross::numeric END AS gross,
                       CASE WHEN refund ~ #{amountPattern} THEN refund::numeric END AS refund
                FROM lines
            ), repeat_buyers AS (
                SELECT buyer FROM paid GROUP BY buyer HAVING COUNT(DISTINCT order_no) >= #{minimumOrders}
            )
            SELECT COUNT(*) AS paid_rows,
                   CASE WHEN COUNT(order_no) = COUNT(*) THEN COUNT(DISTINCT order_no) END AS paid_orders,
                   CASE WHEN COUNT(buyer) = COUNT(*) THEN COUNT(DISTINCT buyer) END AS paying_users,
                   CASE WHEN COUNT(order_no) = COUNT(*) AND COUNT(buyer) = COUNT(*)
                        THEN (SELECT COUNT(*) FROM repeat_buyers) END AS repeat_buyers,
                   CASE WHEN COUNT(sku) = COUNT(*) THEN COUNT(DISTINCT sku) END AS sold_skus,
                   CASE WHEN COUNT(gross) = COUNT(*) THEN COALESCE(SUM(gross), 0) END AS gross_gmv,
                   CASE WHEN COUNT(refund) = COUNT(*) THEN COALESCE(SUM(refund), 0) END AS refund_amount
            FROM paid
            </script>
            """)
    PaidSalesSummary paidSales(@Param("tenantId") Long tenantId, @Param("versionId") Long versionId,
                               @Param("asOf") LocalDate asOf, @Param("columns") Map<String, String> columns,
                               @Param("paidStatuses") List<String> paidStatuses,
                               @Param("minimumOrders") int minimumOrders, @Param("amountPattern") String amountPattern);

    /** Rows whose mapped field is missing or blank. */
    @Select("""
            SELECT COUNT(*)
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
              AND (jsonb_extract_path_text(data, #{field,jdbcType=VARCHAR}) IS NULL
                   OR btrim(jsonb_extract_path_text(data, #{field,jdbcType=VARCHAR})) = '')
            """)
    long countBlank(@Param("versionId") Long versionId, @Param("field") String field);

    /** Number of rows sharing a non-blank key with another row. */
    @Select("""
            SELECT COALESCE(SUM(duplicated), 0)
            FROM (
                SELECT COUNT(*) AS duplicated
                FROM insight_dataset_row
                WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
                  AND jsonb_extract_path_text(data, #{field,jdbcType=VARCHAR}) IS NOT NULL
                  AND btrim(jsonb_extract_path_text(data, #{field,jdbcType=VARCHAR})) <> ''
                GROUP BY jsonb_extract_path_text(data, #{field,jdbcType=VARCHAR})
                HAVING COUNT(*) > 1
            ) grouped
            """)
    long countDuplicateKeys(@Param("versionId") Long versionId, @Param("field") String field);
}
