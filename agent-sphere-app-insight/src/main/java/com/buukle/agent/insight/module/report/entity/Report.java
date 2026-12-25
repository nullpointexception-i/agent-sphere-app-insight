package com.buukle.agent.insight.module.report.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Generated operations report (JSON plus rendered HTML). */
@Data
@TableName(value = "insight_report", autoResultMap = true)
public class Report {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long datasetVersionId;
    private String period;
    private String scope;
    private String perspective;
    private String status;
    private Long templateId;
    private String templateName;
    private Integer templateVersion;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String sectionCodes;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String jsonBody;

    private String htmlBody;
    private String reviewStatus;
    private Long reviewedBy;
    private LocalDateTime reviewedAt;
    private LocalDateTime publishedAt;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
