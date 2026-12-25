package com.buukle.agent.insight.module.metric.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Approved or draft goal for one metric period. */
@Data
@TableName("insight_metric_goal")
public class MetricGoal {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String metricCode;
    private String period;
    private String department;
    private BigDecimal targetValue;
    private String unit;
    private String source;
    private String direction;
    private String status;
    private Long approvedBy;
    private LocalDateTime approvedAt;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
