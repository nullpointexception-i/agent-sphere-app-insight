package com.buukle.agent.insight.module.method.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/** Creates or updates an analysis method. */
public record MethodCreateDTO(
        @NotBlank String name,
        String category,
        String description,
        List<String> steps,
        String applicableScope,
        String evidenceRequirements,
        String problem,
        String dataScope,
        String output,
        String humanReview) {
}
