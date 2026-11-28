package com.buukle.agent.insight.module.trace.mapper;

import com.buukle.agent.insight.module.trace.dto.CashflowVO;
import com.buukle.agent.insight.module.trace.dto.DeliveryVO;
import com.buukle.agent.insight.module.trace.dto.TraceRowVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface TraceMapper {

    /** Searches imported rows by a free-text keyword across all mapped values. */
    @Select("""
            SELECT row_no AS rowNo, data::text AS data
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
              AND (CAST(#{keyword} AS text) = ''
                   OR data::text ILIKE '%' || CAST(#{keyword} AS text) || '%')
            ORDER BY row_no
            LIMIT #{limit}
            """)
    List<TraceRowVO> search(@Param("versionId") Long versionId,
                            @Param("keyword") String keyword,
                            @Param("limit") int limit);

    /** Aggregates delivered and on-time quantities by order line. */
    @Select("""
            SELECT COALESCE(NULLIF(jsonb_extract_path_text(data, #{orderField}), ''), 'unknown') AS objectKey,
                   COUNT(*) AS lineCount,
                   COALESCE(SUM(CAST(NULLIF(jsonb_extract_path_text(data, #{deliveredField}), '') AS numeric)), 0) AS delivered,
                   COALESCE(SUM(CAST(NULLIF(jsonb_extract_path_text(data, #{onTimeField}), '') AS numeric)), 0) AS onTime,
                   CASE WHEN COALESCE(SUM(CAST(NULLIF(jsonb_extract_path_text(data, #{deliveredField}), '') AS numeric)), 0) = 0
                       THEN NULL
                       ELSE ROUND(COALESCE(SUM(CAST(NULLIF(jsonb_extract_path_text(data, #{onTimeField}), '') AS numeric)), 0)
                            / NULLIF(SUM(CAST(NULLIF(jsonb_extract_path_text(data, #{deliveredField}), '') AS numeric)), 0), 4)
                   END AS onTimeRate
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
            GROUP BY objectKey
            ORDER BY objectKey
            LIMIT #{limit}
            """)
    List<DeliveryVO> deliveries(@Param("versionId") Long versionId,
                                @Param("orderField") String orderField,
                                @Param("deliveredField") String deliveredField,
                                @Param("onTimeField") String onTimeField,
                                @Param("limit") int limit);

    /** Aggregates receivable balances into ageing buckets by order line. */
    @Select("""
            SELECT COALESCE(NULLIF(jsonb_extract_path_text(data, #{orderField}), ''), 'unknown') AS objectKey,
                   COALESCE(SUM(CAST(NULLIF(jsonb_extract_path_text(data, #{receivableField}), '') AS numeric)), 0) AS receivable,
                   COALESCE(SUM(CASE WHEN COALESCE(CAST(NULLIF(jsonb_extract_path_text(data, #{overdueField}), '') AS numeric), 0) <= 0
                       THEN CAST(NULLIF(jsonb_extract_path_text(data, #{receivableField}), '') AS numeric) ELSE 0 END), 0) AS current,
                   COALESCE(SUM(CASE WHEN CAST(NULLIF(jsonb_extract_path_text(data, #{overdueField}), '') AS numeric) BETWEEN 1 AND 30
                       THEN CAST(NULLIF(jsonb_extract_path_text(data, #{receivableField}), '') AS numeric) ELSE 0 END), 0) AS days1To30,
                   COALESCE(SUM(CASE WHEN CAST(NULLIF(jsonb_extract_path_text(data, #{overdueField}), '') AS numeric) BETWEEN 31 AND 60
                       THEN CAST(NULLIF(jsonb_extract_path_text(data, #{receivableField}), '') AS numeric) ELSE 0 END), 0) AS days31To60,
                   COALESCE(SUM(CASE WHEN CAST(NULLIF(jsonb_extract_path_text(data, #{overdueField}), '') AS numeric) > 60
                       THEN CAST(NULLIF(jsonb_extract_path_text(data, #{receivableField}), '') AS numeric) ELSE 0 END), 0) AS daysOver60
            FROM insight_dataset_row
            WHERE dataset_version_id = #{versionId} AND delete_flag = FALSE
            GROUP BY objectKey
            ORDER BY objectKey
            LIMIT #{limit}
            """)
    List<CashflowVO> cashflow(@Param("versionId") Long versionId,
                              @Param("orderField") String orderField,
                              @Param("receivableField") String receivableField,
                              @Param("overdueField") String overdueField,
                              @Param("limit") int limit);
}
