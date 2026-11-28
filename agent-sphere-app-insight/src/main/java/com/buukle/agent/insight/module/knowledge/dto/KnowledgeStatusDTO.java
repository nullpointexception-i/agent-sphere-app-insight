package com.buukle.agent.insight.module.knowledge.dto;

import jakarta.validation.constraints.NotBlank;

/** Moves a knowledge item through review and archive states. */
public record KnowledgeStatusDTO(@NotBlank String status) {
}
