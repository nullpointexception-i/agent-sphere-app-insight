package com.buukle.agent.insight.module.action.dto;

import java.time.LocalDateTime;

/** Lightweight plan revision entry. */
public record PlanVersionVO(
        Long id,
        Integer version,
        String createdByName,
        LocalDateTime createdAt) {
}
