package com.buukle.agent.insight.pack.dto;

import jakarta.validation.constraints.Size;

import java.util.Map;

/** Request to bind a tenant to a pack version. */
public record PackBindDTO(
        @Size(max = 64) String version,
        Map<String, Object> config) {
}
