package com.buukle.agent.insight.module.report.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Reusable report template with an ordered section list. */
@Data
@TableName(value = "insight_report_template", autoResultMap = true)
public class ReportTemplate {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String templateKey;
    private String name;
    private String perspective;
    private String scope;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String sections;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String sectionTitles;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String displayParams;

    private String status;
    private Integer version;
    private String remark;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
