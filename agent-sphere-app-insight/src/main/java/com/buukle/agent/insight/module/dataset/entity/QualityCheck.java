package com.buukle.agent.insight.module.dataset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Result of one quality check against a dataset version. */
@Data
@TableName(value = "insight_quality_check", autoResultMap = true)
public class QualityCheck {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long datasetVersionId;
    private String checkType;
    private String status;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String detail;

    private Boolean deleteFlag;
    private LocalDateTime createdAt;
}
