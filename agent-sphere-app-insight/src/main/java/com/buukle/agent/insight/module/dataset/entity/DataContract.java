package com.buukle.agent.insight.module.dataset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Reviewed data contract for a pack object or semantic field set. */
@Data
@TableName(value = "insight_data_contract", autoResultMap = true)
public class DataContract {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String packCode;
    private String contractCode;
    private String name;
    private String scope;
    private String version;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String fields;

    private String status;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private Long updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
