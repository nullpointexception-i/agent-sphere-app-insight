package com.buukle.agent.insight.module.dataset.mapper;

import com.buukle.agent.insight.module.dataset.dto.CostComponents;
import com.buukle.agent.insight.module.dataset.dto.CostGroup;
import com.buukle.agent.insight.module.dataset.dto.ManufacturingCostRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/** Only the reviewed mart version is eligible, never a similarly named legacy field. */
@Mapper
public interface ManufacturingCostMapper {
    String LEDGER = """
            FROM insight_dataset_row r
            JOIN insight_dataset_version v ON v.tenant_id = r.tenant_id AND v.id = r.dataset_version_id
            JOIN insight_dataset d ON d.tenant_id = v.tenant_id AND d.id = v.dataset_id
            WHERE r.tenant_id = #{tenant} AND v.id = #{version} AND v.as_of = #{asOf}
              AND v.status = 'PUBLISHED' AND d.entity = 'cost'
              AND NOT r.delete_flag AND NOT v.delete_flag AND NOT d.delete_flag
            """;

    @Select("""
            SELECT CASE WHEN COUNT(material) = #{rowCount} THEN SUM(material) END AS material_cost,
                   CASE WHEN COUNT(labor) = #{rowCount} THEN SUM(labor) END AS labor_cost,
                   CASE WHEN COUNT(overhead) = #{rowCount} THEN SUM(overhead) END AS manufacturing_overhead
            FROM (
                SELECT NULLIF(r.data ->> 'material_cost', '')::numeric AS material,
                       NULLIF(r.data ->> 'labor_cost', '')::numeric AS labor,
                       NULLIF(r.data ->> 'manufacturing_overhead', '')::numeric AS overhead
            """ + LEDGER + ") components HAVING COUNT(*) = #{rowCount}")
    CostComponents summarize(@Param("tenant") Long tenant, @Param("version") Long version,
                             @Param("asOf") LocalDate asOf, @Param("rowCount") long rowCount);

    @Select("""
            SELECT r.data ->> 'product_code' AS product_code,
                   SUM((r.data ->> 'material_cost')::numeric) AS material_cost,
                   SUM((r.data ->> 'labor_cost')::numeric) AS labor_cost,
                   SUM((r.data ->> 'manufacturing_overhead')::numeric) AS manufacturing_overhead,
                   COUNT(*) AS row_count
            """ + LEDGER + """
            GROUP BY r.data ->> 'product_code'
            ORDER BY (SUM((r.data ->> 'material_cost')::numeric)
                    + SUM((r.data ->> 'labor_cost')::numeric)
                    + SUM((r.data ->> 'manufacturing_overhead')::numeric)) DESC,
                     r.data ->> 'product_code'
            """)
    List<CostGroup> groups(@Param("tenant") Long tenant, @Param("version") Long version,
                           @Param("asOf") LocalDate asOf);

    @Select("""
            SELECT r.row_no, r.data ->> 'product_code' AS product_code,
                   (r.data ->> 'material_cost')::numeric AS material_cost,
                   (r.data ->> 'labor_cost')::numeric AS labor_cost,
                   (r.data ->> 'manufacturing_overhead')::numeric AS manufacturing_overhead
            """ + LEDGER + """
              AND r.data ->> 'product_code' = #{product}
            ORDER BY r.row_no, r.id LIMIT #{size} OFFSET #{offset}
            """)
    List<ManufacturingCostRow> rowsByProduct(@Param("tenant") Long tenant, @Param("version") Long version,
                                              @Param("asOf") LocalDate asOf, @Param("product") String product,
                                              @Param("offset") long offset, @Param("size") int size);

    @Select("""
            SELECT r.row_no, r.data ->> 'product_code' AS product_code,
                   (r.data ->> 'material_cost')::numeric AS material_cost,
                   (r.data ->> 'labor_cost')::numeric AS labor_cost,
                   (r.data ->> 'manufacturing_overhead')::numeric AS manufacturing_overhead
            """ + LEDGER + """
            ORDER BY r.row_no, r.id LIMIT #{size} OFFSET #{offset}
            """)
    List<ManufacturingCostRow> rows(@Param("tenant") Long tenant, @Param("version") Long version,
                                    @Param("asOf") LocalDate asOf, @Param("offset") long offset,
                                    @Param("size") int size);
}
