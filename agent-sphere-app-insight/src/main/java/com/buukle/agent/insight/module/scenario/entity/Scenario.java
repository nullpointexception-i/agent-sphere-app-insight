package com.buukle.agent.insight.module.scenario.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Saved what-if scenario with assumptions and computed result snapshots. */
@Data
@TableName(value = "insight_scenario", autoResultMap = true)
public class Scenario {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long datasetVersionId;
    private String name;
    private String scenarioType;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String assumptions;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String result;

    private String status;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
