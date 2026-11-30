package com.buukle.agent.insight.module.method.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Reviewed analysis method that can be applied to a dataset version. */
@Data
@TableName(value = "insight_analysis_method", autoResultMap = true)
public class AnalysisMethod {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String name;
    private String category;
    private String description;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String steps;

    private String applicableScope;
    private String evidenceRequirements;
    private String problem;
    private String dataScope;
    private String output;
    private String humanReview;
    private String status;
    private Integer version;
    private String reviewedBy;
    private LocalDateTime reviewedAt;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
