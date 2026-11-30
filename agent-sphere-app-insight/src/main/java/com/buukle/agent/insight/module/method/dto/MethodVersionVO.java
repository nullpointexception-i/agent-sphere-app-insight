package com.buukle.agent.insight.module.method.dto;

import java.time.LocalDateTime;

/** Lightweight method revision entry for the detail drawer. */
public record MethodVersionVO(
        Long id,
        Integer version,
        String createdByName,
        LocalDateTime createdAt) {
}
