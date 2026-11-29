package com.buukle.agent.insight.module.metric.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Versioned benchmark for a metric comparison. */
@Data
@TableName("insight_metric_benchmark")
public class MetricBenchmark {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String metricCode;
    private String scopeType;
    private String scopeKey;
    private String benchmarkType;
    private String name;
    private BigDecimal value;
    private String source;
    private String startPeriod;
    private String endPeriod;
    private String status;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
