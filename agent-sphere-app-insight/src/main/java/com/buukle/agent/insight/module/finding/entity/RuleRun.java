package com.buukle.agent.insight.module.finding.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** One rule execution over a dataset version. */
@Data
@TableName("insight_rule_run")
public class RuleRun {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String packCode;
    private Long datasetVersionId;
    private String period;
    private String status;
    private Integer ruleCount;
    private Integer findingCount;
    private String message;
    private Boolean deleteFlag;
    private LocalDateTime createdAt;
    private LocalDateTime finishedAt;
}
