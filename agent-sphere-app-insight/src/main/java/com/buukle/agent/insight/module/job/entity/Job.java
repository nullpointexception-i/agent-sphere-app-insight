package com.buukle.agent.insight.module.job.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Durable background job queued in Postgres. */
@Data
@TableName(value = "insight_job", autoResultMap = true)
public class Job {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String type;
    private String status;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String payload;

    private Integer progress;
    private String message;
    private String idempotencyKey;
    private String lockedBy;
    private LocalDateTime lockedUntil;
    private Integer attempts;
    private Integer maxAttempts;
    private String errorMessage;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
}
