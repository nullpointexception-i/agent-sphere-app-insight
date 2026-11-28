package com.buukle.agent.insight.security.dto;

import java.time.Instant;
import java.util.List;

/** Identity claims resolved from AgentSphere introspection. */
public record AsClaims(
        boolean active,
        Long userId,
        String username,
        Long tenantId,
        String tenantCode,
        String tenantStatus,
        List<String> roles,
        Instant expiresAt) {

    public static final String REQUEST_ATTRIBUTE = "insight.as.claims";
    public static final String TENANT_STATUS_ACTIVE = "ACTIVE";

    public AsClaims {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }

    public boolean tenantActive() {
        return tenantStatus == null || TENANT_STATUS_ACTIVE.equalsIgnoreCase(tenantStatus);
    }
}
