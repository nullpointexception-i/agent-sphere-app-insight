package com.buukle.agent.insight.module.audit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Append-only audit record for business actions. */
@Data
@TableName(value = "insight_audit_log", autoResultMap = true)
public class AuditLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long userId;
    private String username;
    private String action;
    private String objectType;
    private String objectId;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String detail;

    private LocalDateTime createdAt;
}
