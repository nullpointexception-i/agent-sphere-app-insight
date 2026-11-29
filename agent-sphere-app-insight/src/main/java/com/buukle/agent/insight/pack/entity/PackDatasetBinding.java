package com.buukle.agent.insight.pack.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** Mapping from a pack object type to an imported dataset sheet/version. */
@Data
@TableName("insight_pack_dataset_binding")
public class PackDatasetBinding {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String packCode;
    private String objectType;
    private Long datasetId;
    private Long datasetVersionId;
    private String sheetName;
    private String grain;
    private String periodField;
    private String status;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
