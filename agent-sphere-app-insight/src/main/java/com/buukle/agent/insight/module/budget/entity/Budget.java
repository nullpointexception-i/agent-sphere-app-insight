package com.buukle.agent.insight.module.budget.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Budget target for one metric, year and department. */
@Data
@TableName("insight_budget")
public class Budget {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Integer budgetYear;
    private String department;
    private String metricCode;
    private BigDecimal targetValue;
    private Integer version;
    private String status;
    private String remark;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
