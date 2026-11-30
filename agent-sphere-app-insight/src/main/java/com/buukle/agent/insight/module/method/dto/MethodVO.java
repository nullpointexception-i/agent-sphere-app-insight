package com.buukle.agent.insight.module.method.dto;

import java.time.LocalDateTime;
import java.util.List;

/** Analysis method exposed to the skills page. */
public record MethodVO(
        Long id,
        String name,
        String category,
        String description,
        List<String> steps,
        String applicableScope,
        String evidenceRequirements,
        String problem,
        String dataScope,
        String output,
        String humanReview,
        String status,
        Integer version,
        String ownerName,
        String reviewedBy,
        LocalDateTime reviewedAt,
        LocalDateTime createdAt) {
}
