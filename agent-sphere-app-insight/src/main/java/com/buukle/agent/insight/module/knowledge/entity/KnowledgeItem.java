package com.buukle.agent.insight.module.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** Reviewed operations knowledge item. */
@Data
@TableName("insight_knowledge_item")
public class KnowledgeItem {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String title;
    private String category;
    private String department;
    private String summary;
    private String content;
    private String applicableConditions;
    private String sourceType;
    private Long sourceId;
    private String status;
    private Integer version;
    private Long ownerId;
    private String ownerName;
    private Long reviewerId;
    private LocalDateTime publishedAt;
    private Boolean deleteFlag;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
