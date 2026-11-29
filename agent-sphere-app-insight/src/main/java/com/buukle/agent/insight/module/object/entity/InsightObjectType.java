package com.buukle.agent.insight.module.object.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Registered semantic object type for one pack. */
@Data
@TableName(value = "insight_object_type", autoResultMap = true)
public class InsightObjectType {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String packCode;
    private String typeCode;
    private String name;
    private String grain;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String keyFields;

    private String temporalRule;
    private String sourceTable;
    private String status;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
