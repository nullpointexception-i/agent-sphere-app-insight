package com.buukle.agent.insight.module.analysis.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** Saved conversation result from the Ask Operations AI workspace. */
@Data
@TableName("insight_analysis")
public class AnalysisRecord {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long userId;
    private String username;
    private String question;
    private String answer;
    private Long sessionId;
    private Long runId;
    private Long datasetVersionId;
    private String status;
    private Boolean deleteFlag;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
