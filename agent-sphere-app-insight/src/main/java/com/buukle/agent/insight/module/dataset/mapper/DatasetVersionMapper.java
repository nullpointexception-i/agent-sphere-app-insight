package com.buukle.agent.insight.module.dataset.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;

@Mapper
public interface DatasetVersionMapper extends BaseMapper<DatasetVersion> {
    @Select("""
            <script>
            SELECT EXISTS (SELECT 1 FROM insight_dataset_version v JOIN insight_dataset d
                ON d.tenant_id = v.tenant_id AND d.id = v.dataset_id
                WHERE v.tenant_id = #{tenant} AND NOT v.delete_flag AND NOT d.delete_flag
                    AND d.entity IN ('sales', 'cost', 'expense', 'after_sales', 'inventory', 'picking', 'budget', 'monthly') AND v.id IN
                    <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>)
            </script>
            """)
    boolean containsBusinessTable(@Param("ids") Collection<Long> ids, @Param("tenant") Long tenant);
}
