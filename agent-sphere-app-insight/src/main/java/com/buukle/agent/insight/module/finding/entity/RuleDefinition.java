package com.buukle.agent.insight.module.finding.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** Versioned rule definition supplied by an industry pack. */
@Data
@TableName("insight_rule_definition")
public class RuleDefinition {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String packCode;
    private String ruleCode;
    private String name;
    private String grain;
    private String formula;
    private String ownerDepartment;
    private String overlapGroup;
    private String version;
    private String status;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
