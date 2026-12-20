package com.buukle.agent.insight.module.dataset.mapper;

import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseVO.Source;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.SelectProvider;

import java.time.LocalDate;
import java.util.List;

/** Reads confirmed import provenance and independently reconciles the selected mart rows. */
@Mapper
public interface MonthlySourceMapper {
    String REVIEWED = """
            FROM insight_dataset_version v
            JOIN insight_dataset d ON d.id = v.dataset_id AND d.tenant_id = v.tenant_id AND NOT d.delete_flag
            JOIN insight_import_result r ON r.dataset_version_id = v.id AND r.tenant_id = v.tenant_id
                AND r.dataset_id = d.id AND r.status = 'SUCCEEDED' AND NOT r.delete_flag
            JOIN insight_import_file f ON f.id = r.file_id AND f.batch_id = r.batch_id AND f.tenant_id = v.tenant_id
                AND f.status = 'SUCCEEDED' AND NOT f.delete_flag AND f.sales_mapping IS NOT NULL
            WHERE v.tenant_id = #{tenant} AND NOT v.delete_flag AND v.status IN ('RELEASED', 'PUBLISHED')
                AND v.as_of IS NOT NULL AND v.row_count > 0 AND v.row_count = r.row_count
                AND d.entity IN ('sales', 'cost', 'expense', 'after_sales', 'inventory', 'picking', 'budget')
                AND COALESCE(f.sales_mapping ->> 'tableType', 'sales') = d.entity
            """;

    @Select("SELECT DISTINCT v.as_of " + REVIEWED + " ORDER BY v.as_of DESC")
    List<LocalDate> dates(@Param("tenant") Long tenant);

    /** Required-field conditions and counts come from one definition in {@link MonthlySourceSql}. */
    @SelectProvider(type = MonthlySourceSql.class, method = "candidates")
    List<Source> candidates(@Param("tenant") Long tenant, @Param("asOf") LocalDate asOf);

    /** Legacy direct imports and manually remapped sales can still yield missing-input metrics, not combinations. */
    @Select("""
            SELECT NOT EXISTS (SELECT 1 FROM insight_import_file f JOIN insight_dataset_version v
                    ON v.tenant_id = f.tenant_id AND v.file_hash = f.file_hash
                    WHERE v.tenant_id = #{tenant} AND v.id = #{id} AND f.sales_mapping IS NOT NULL)
            OR (EXISTS (SELECT 1 FROM insight_field_mapping m WHERE m.tenant_id = #{tenant}
                    AND m.dataset_version_id = #{id} AND NOT m.delete_flag AND m.entity = 'upload')
                AND EXISTS (SELECT 1 FROM insight_import_result r JOIN insight_import_file f
                    ON f.id = r.file_id AND f.tenant_id = r.tenant_id AND f.status = 'SUCCEEDED' AND NOT f.delete_flag
                    WHERE r.tenant_id = #{tenant} AND r.dataset_version_id = #{id}
                        AND r.status = 'SUCCEEDED' AND NOT r.delete_flag))
            """)
    boolean legacySales(@Param("tenant") Long tenant, @Param("id") Long id);

    /** Serialize confirmations, including first publication when there is no existing row to lock. */
    @Select("SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(#{asOf}::text, #{tenant}))")
    int lockMonth(@Param("tenant") Long tenant, @Param("asOf") LocalDate asOf);
}
