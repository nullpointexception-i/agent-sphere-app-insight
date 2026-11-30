package com.buukle.agent.insight.module.action.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Business proposal linked to a finding or scenario. */
@Data
@TableName("insight_proposal")
public class Proposal {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String title;
    private Long findingId;
    private Long scenarioId;
    private Long planId;
    private String owner;
    private String summary;
    private String status;
    private LocalDate dueDate;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
