package com.buukle.agent.insight.module.audit.dto;

import java.time.LocalDateTime;

/** Audit record exposed to administrators. */
public record AuditLogVO(
        Long id,
        String action,
        String objectType,
        String objectId,
        String detail,
        String username,
        LocalDateTime createdAt) {
}
