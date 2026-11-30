package com.buukle.agent.insight.module.finding.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Persisted rule hit for one dataset version. */
@Data
@TableName("insight_finding")
public class Finding {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long datasetVersionId;
    private String ruleId;
    private String period;
    private String objectKey;
    private BigDecimal observedValue;
    private BigDecimal baselineValue;
    private BigDecimal amountAtRisk;
    private String status;
    private String causeStatus;
    private String explanation;
    private String followUp;
    private String ruleVersion;
    private String ownerDepartment;
    private String ownerName;
    private LocalDate dueDate;
    private String overlapGroup;
    private String evidenceLevel;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String ruleSnapshot;

    private Boolean deleteFlag;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
