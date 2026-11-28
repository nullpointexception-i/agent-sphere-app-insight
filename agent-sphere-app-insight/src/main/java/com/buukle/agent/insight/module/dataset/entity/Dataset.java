package com.buukle.agent.insight.module.dataset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** Registered dataset (one per imported workbook). */
@Data
@TableName("insight_dataset")
public class Dataset {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long datasourceId;
    private String name;
    private String entity;
    private String grain;
    private String status;
    private String remark;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private Long updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
