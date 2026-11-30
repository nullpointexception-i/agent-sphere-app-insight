package com.buukle.agent.insight.module.method.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Immutable snapshot of an analysis method revision. */
@Data
@TableName(value = "insight_analysis_method_version", autoResultMap = true)
public class AnalysisMethodVersion {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long methodId;
    private Integer version;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String snapshot;

    private String createdByName;
    private LocalDateTime createdAt;
}
