package com.buukle.agent.insight.module.datasource.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** Per-sheet outcome of one uploaded workbook. */
@Data
@TableName("insight_import_result")
public class ImportResult {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long batchId;
    private Long fileId;
    private Long tenantId;
    private String sheetName;
    private Long datasetId;
    private Long datasetVersionId;
    private String version;
    private Long rowCount;
    private String status;
    private String message;
    private Boolean deleteFlag;
    private LocalDateTime createdAt;
}
