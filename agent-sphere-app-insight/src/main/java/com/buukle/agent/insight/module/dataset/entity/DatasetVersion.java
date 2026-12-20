package com.buukle.agent.insight.module.dataset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Immutable snapshot of a dataset as imported. */
@Data
@TableName(value = "insight_dataset_version", autoResultMap = true)
public class DatasetVersion {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long datasetId;
    private String version;
    private String status;
    private LocalDate asOf;
    private Long rowCount;
    private String fileHash;
    private Long monthlyBase;
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String monthlySources;
    private String remark;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
