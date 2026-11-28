package com.buukle.agent.insight.module.dataset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.buukle.agent.insight.infra.persistence.JsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/** One imported row stored as a JSON document keyed by physical column. */
@Data
@TableName(value = "insight_dataset_row", autoResultMap = true)
public class DatasetRow {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long datasetVersionId;
    private Integer rowNo;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String data;

    private Boolean deleteFlag;
    private LocalDateTime createdAt;
}
