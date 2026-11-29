package com.buukle.agent.insight.module.datasource.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** One batch of uploaded Excel workbooks processed by background jobs. */
@Data
@TableName("insight_import_batch")
public class ImportBatch {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String status;
    private Integer totalFiles;
    private Integer succeededFiles;
    private Integer failedFiles;
    private Boolean importAllSheets;
    private String period;
    private String message;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime finishedAt;
}
