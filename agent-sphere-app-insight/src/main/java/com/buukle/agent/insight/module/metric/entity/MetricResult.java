package com.buukle.agent.insight.module.metric.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Immutable metric result for one dataset version, period, scope and dimension set. */
@Data
@TableName(value = "insight_metric_result", autoResultMap = true)
public class MetricResult {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String packCode;
    private String metricCode;
    private String metricVersion;
    private Long datasetVersionId;
    private String period;
    private LocalDate asOf;
    private String scopeType;
    private String scopeKey;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String dimensions;

    private BigDecimal value;
    private BigDecimal numerator;
    private BigDecimal denominator;
    private String unit;
    private String formulaSnapshot;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String sourceRef;

    private String status;
    private Boolean deleteFlag;
    private LocalDateTime createdAt;
}
