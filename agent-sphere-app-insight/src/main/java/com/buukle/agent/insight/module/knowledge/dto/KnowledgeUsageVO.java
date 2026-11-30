package com.buukle.agent.insight.module.knowledge.dto;

import java.time.LocalDateTime;

/** One reuse record shown in the knowledge detail drawer. */
public record KnowledgeUsageVO(
        Long id,
        String scene,
        String userName,
        LocalDateTime createdAt) {
}
