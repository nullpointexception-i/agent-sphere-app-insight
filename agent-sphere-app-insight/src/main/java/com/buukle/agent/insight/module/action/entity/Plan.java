package com.buukle.agent.insight.module.action.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** Business plan with target, owner and measure. */
@Data
@TableName("insight_plan")
public class Plan {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String title;
    private Long findingId;
    private String owner;
    private String period;
    private String status;
    private String target;
    private String measure;
    private String actual;
    private String feedbackNote;
    private LocalDateTime feedbackAt;
    private Boolean deleteFlag;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
