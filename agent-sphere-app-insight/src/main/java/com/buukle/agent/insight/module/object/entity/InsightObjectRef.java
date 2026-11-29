package com.buukle.agent.insight.module.object.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Addressable business object key, optionally tied to a source row. */
@Data
@TableName(value = "insight_object_ref", autoResultMap = true)
public class InsightObjectRef {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String packCode;
    private String typeCode;
    private String objectKey;
    private String displayName;
    private String sourceTable;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String sourceKey;

    private LocalDate asOf;
    private String status;
    private Boolean deleteFlag;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
