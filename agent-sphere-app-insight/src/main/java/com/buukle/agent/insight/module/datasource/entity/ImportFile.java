package com.buukle.agent.insight.module.datasource.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** One uploaded workbook inside a batch; the byte content is cleared after processing. */
@Data
@TableName(value = "insight_import_file", autoResultMap = true)
public class ImportFile {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long batchId;
    private Long tenantId;
    private String fileName;
    private String contentType;
    private Long sizeBytes;
    private String fileHash;

    /** Cleared after processing; ALWAYS lets updateById persist the null. */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private byte[] content;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String salesMapping;
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String salesSummary;

    private String status;
    private String message;
    private Integer sheetsTotal;
    private Integer sheetsSucceeded;
    private Integer sheetsFailed;
    private Long jobId;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime finishedAt;
}
