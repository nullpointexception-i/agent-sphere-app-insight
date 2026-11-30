package com.buukle.agent.insight.module.action.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record ProposalVO(
        Long id,
        String title,
        Long findingId,
        Long scenarioId,
        Long planId,
        String owner,
        String summary,
        String status,
        LocalDate dueDate,
        LocalDateTime createdAt) {
}
