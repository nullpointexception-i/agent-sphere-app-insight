package com.buukle.agent.insight.module.action.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Improvement action created from a finding or manually. */
@Data
@TableName("insight_action")
public class ActionItem {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long findingId;
    private Long planId;
    private Long datasetVersionId;
    private String title;
    private String owner;
    private LocalDate dueDate;
    private String measure;
    private String status;
    private String evidenceNote;
    private String verification;
    private String decisionStatus;
    private String executionStatus;
    private String effectStatus;
    private String baselinePeriod;
    private BigDecimal baselineValue;
    private String targetPeriod;
    private BigDecimal targetValue;
    private BigDecimal actualValue;
    private String ownerDepartment;
    private String sourceType;
    private LocalDateTime closedAt;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
