package com.buukle.agent.insight.module.dataset.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.Map;

/** Request to save a reviewed data contract. */
public record DataContractDTO(
        @NotBlank String code,
        @NotBlank String name,
        String scope,
        @NotBlank String version,
        Map<String, Object> fields,
        String status) {
}
