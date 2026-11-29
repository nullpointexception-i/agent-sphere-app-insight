package com.buukle.agent.insight.module.dataset.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.buukle.agent.insight.module.dataset.dto.FindingCandidate;
import com.buukle.agent.insight.module.dataset.entity.DatasetRow;
import com.buukle.agent.insight.module.metric.dto.MetricBreakdownVO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.util.List;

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
