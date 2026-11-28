package com.buukle.agent.insight.module.metric.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** Registered metric definition bound to semantic fields. */
@Data
@TableName("insight_metric")
public class Metric {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String code;
    private String name;
    private String unit;
    private String aggregation;
    private String grain;
    private String source;
    private String definition;
    private String limitations;
    private String version;
    private String status;
    private Boolean deleteFlag;
    private String numeratorField;
    private String denominatorField;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
