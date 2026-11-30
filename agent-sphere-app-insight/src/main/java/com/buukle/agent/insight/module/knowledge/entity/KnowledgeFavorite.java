package com.buukle.agent.insight.module.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** Per-user favourite marker for a knowledge item. */
@Data
@TableName("insight_knowledge_favorite")
public class KnowledgeFavorite {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long knowledgeId;
    private Long userId;
    private LocalDateTime createdAt;
}
