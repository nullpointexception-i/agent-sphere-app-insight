package com.buukle.agent.insight.module.action.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Immutable snapshot of a plan revision. */
@Data
@TableName(value = "insight_plan_version", autoResultMap = true)
public class PlanVersion {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long planId;
    private Integer version;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String snapshot;

    private String createdByName;
    private LocalDateTime createdAt;
}
