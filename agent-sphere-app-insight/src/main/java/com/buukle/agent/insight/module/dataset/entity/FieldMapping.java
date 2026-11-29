package com.buukle.agent.insight.module.dataset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** Semantic field mapped to a physical Excel column for one dataset version. */
@Data
@TableName("insight_field_mapping")
public class FieldMapping {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long datasetVersionId;
    private String entity;
    private String semanticField;
    private String physicalColumn;
    private String label;
    private String dataType;
    private String unit;
    private Boolean pii;
    private Boolean deleteFlag;
    private LocalDateTime createdAt;
}
