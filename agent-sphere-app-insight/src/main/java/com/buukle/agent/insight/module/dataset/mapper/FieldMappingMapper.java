package com.buukle.agent.insight.module.dataset.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.buukle.agent.insight.module.dataset.entity.FieldMapping;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface FieldMappingMapper extends BaseMapper<FieldMapping> {

    @Insert("""
            <script>
            INSERT INTO insight_field_mapping
                (tenant_id, dataset_version_id, entity, semantic_field, physical_column,
                 label, data_type, unit, pii)
            VALUES
            <foreach collection="mappings" item="mapping" separator=",">
                (#{mapping.tenantId}, #{mapping.datasetVersionId}, #{mapping.entity},
                 #{mapping.semanticField}, #{mapping.physicalColumn}, #{mapping.label},
                 #{mapping.dataType}, #{mapping.unit}, COALESCE(#{mapping.pii}, FALSE))
            </foreach>
            </script>
            """)
    int insertBatch(@Param("mappings") List<FieldMapping> mappings);
}
