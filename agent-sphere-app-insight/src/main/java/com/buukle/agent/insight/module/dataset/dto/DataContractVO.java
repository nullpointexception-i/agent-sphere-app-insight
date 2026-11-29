package com.buukle.agent.insight.module.dataset.dto;

import java.time.LocalDateTime;
import java.util.Map;

/** Data contract exposed to the UI. */
public record DataContractVO(
        Long id,
        String code,
        String name,
        String scope,
        String version,
        Map<String, Object> fields,
        String status,
        LocalDateTime updatedAt) {
}
