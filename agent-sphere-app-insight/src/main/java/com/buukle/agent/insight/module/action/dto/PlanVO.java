package com.buukle.agent.insight.module.action.dto;

import java.time.LocalDateTime;

public record PlanVO(
        Long id,
        String title,
        Long findingId,
        String owner,
        String period,
        String status,
        String target,
        String measure,
        String actual,
        String feedbackNote,
        LocalDateTime feedbackAt,
        LocalDateTime createdAt) {
}
