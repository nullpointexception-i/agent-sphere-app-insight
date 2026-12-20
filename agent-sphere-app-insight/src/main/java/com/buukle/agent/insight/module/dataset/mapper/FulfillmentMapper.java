package com.buukle.agent.insight.module.dataset.mapper;

import com.buukle.agent.insight.module.dataset.dto.FulfillmentFields;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;

/** Missing measures must not turn into a partial monthly sum. */
@Mapper
public interface FulfillmentMapper {
    @Select("""
            SELECT CASE WHEN COUNT(opening) = #{rows} THEN SUM(opening) END AS opening_inventory,
                   CASE WHEN COUNT(closing) = #{rows} THEN SUM(closing) END AS closing_inventory,
                   CASE WHEN COUNT(lines) = #{rows} THEN SUM(lines) END AS picking_lines,
                   CASE WHEN COUNT(errors) = #{rows} THEN SUM(errors) END AS picking_error_lines
              FROM (
                  SELECT NULLIF(r.data ->> 'opening_inventory', '')::numeric AS opening,
                         NULLIF(r.data ->> 'closing_inventory', '')::numeric AS closing,
                         NULLIF(r.data ->> 'picking_lines', '')::numeric AS lines,
                         NULLIF(r.data ->> 'picking_error_lines', '')::numeric AS errors
                    FROM insight_dataset_row r
                    JOIN insight_dataset_version v ON v.tenant_id = r.tenant_id AND v.id = r.dataset_version_id
                    JOIN insight_dataset d ON d.tenant_id = v.tenant_id AND d.id = v.dataset_id
                   WHERE r.tenant_id = #{tenant} AND v.id = #{version} AND v.as_of = #{asOf}
                     AND v.status = 'PUBLISHED' AND d.entity = #{table}
                     AND NOT r.delete_flag AND NOT v.delete_flag AND NOT d.delete_flag
              ) measures HAVING COUNT(*) = #{rows}
            """)
    FulfillmentFields summarize(@Param("tenant") Long tenant, @Param("version") Long version,
                                @Param("asOf") LocalDate asOf, @Param("table") String table, @Param("rows") long rows);
}
