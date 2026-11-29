package com.buukle.agent.insight.pack.dto;

import java.time.LocalDateTime;
import java.util.Map;

/** Tenant pack binding exposed to the UI. */
public record PackBindingVO(
        Long id,
        Long tenantId,
        String packCode,
        String packVersion,
        String status,
        Map<String, Object> config,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
