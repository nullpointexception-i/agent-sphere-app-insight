package com.buukle.agent.insight.module.datasource.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.buukle.agent.insight.module.datasource.entity.ImportFile;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ImportFileMapper extends BaseMapper<ImportFile> {

    /** Only read layout rules, never previous file contents, dates or amounts. */
    @Select("""
            <script>
            SELECT rule FROM (
                SELECT DISTINCT ON (sales_mapping ->> 'layout') sales_mapping::text AS rule, id
                FROM insight_import_file
                WHERE tenant_id = #{tenantId} AND delete_flag = FALSE AND status = 'SUCCEEDED'
                    AND sales_mapping IS NOT NULL AND sales_mapping ->> 'sheet' IN
                    <foreach item="sheet" collection="sheets" open="(" separator="," close=")">#{sheet}</foreach>
                ORDER BY sales_mapping ->> 'layout', id DESC
            ) confirmed ORDER BY id DESC
            </script>
            """)
    List<String> salesLayouts(@Param("tenantId") Long tenantId, @Param("sheets") List<String> sheets);
}
