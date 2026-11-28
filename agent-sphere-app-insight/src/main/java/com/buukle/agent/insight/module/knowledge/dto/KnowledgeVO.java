package com.buukle.agent.insight.module.knowledge.dto;

import java.time.LocalDateTime;

/** Knowledge item exposed to the UI. */
public record KnowledgeVO(
        Long id,
        String title,
        String category,
        String department,
        String summary,
        String content,
        String applicableConditions,
        String status,
        Integer version,
        String ownerName,
        LocalDateTime publishedAt,
        LocalDateTime createdAt) {
}
