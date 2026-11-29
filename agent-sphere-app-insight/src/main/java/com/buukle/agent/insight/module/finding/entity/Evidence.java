package com.buukle.agent.insight.module.finding.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** Source record proving a finding. */
@Data
@TableName(value = "insight_evidence", autoResultMap = true)
public class Evidence {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long findingId;
    private String sourceTable;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String sourceKey;

    private String sourceObject;
    private String queryRef;
    private String objectType;
    private String objectKey;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String recalculation;

    private Boolean deleteFlag;
    private LocalDateTime createdAt;
}
