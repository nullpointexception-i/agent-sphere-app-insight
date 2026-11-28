package com.buukle.agent.insight.module.knowledge.dto;

import jakarta.validation.constraints.NotBlank;

/** Creates or updates a knowledge item. */
public record KnowledgeCreateDTO(
        @NotBlank String title,
        String category,
        String department,
        String summary,
        String content,
        String applicableConditions) {
}
