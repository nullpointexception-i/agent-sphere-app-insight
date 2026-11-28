package com.buukle.agent.insight.module.datasource.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Registered data source (Excel upload, JDBC, MCP or API). */
@Data
@TableName(value = "insight_datasource", autoResultMap = true)
public class Datasource {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String name;
    private String sourceType;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String config;

    private String status;
    private String remark;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private Long updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
