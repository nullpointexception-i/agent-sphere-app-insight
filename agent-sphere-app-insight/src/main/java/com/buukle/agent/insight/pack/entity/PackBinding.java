package com.buukle.agent.insight.pack.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Tenant binding to one industry pack version. */
@Data
@TableName(value = "insight_pack_binding", autoResultMap = true)
public class PackBinding {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String packCode;
    private String packVersion;
    private String status;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String config;

    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private Long updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
