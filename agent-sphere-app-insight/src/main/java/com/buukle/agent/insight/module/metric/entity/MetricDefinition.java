package com.buukle.agent.insight.module.metric.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Versioned metric definition supplied by a pack. */
@Data
@TableName("insight_metric_definition")
public class MetricDefinition {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String packCode;
    private String metricCode;
    private String name;
    private String unit;
    private String aggregation;
    private String formula;
    private String grain;
    private String timeBasis;
    private String kind;
    private String department;
    private String definition;
    private String limitations;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String tags;

    private String version;
    private String status;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
