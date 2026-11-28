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
    private String status;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String jsonBody;

    private String htmlBody;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
