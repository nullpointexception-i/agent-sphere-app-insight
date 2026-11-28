package com.buukle.agent.insight.module.finding.dto;

import jakarta.validation.constraints.NotBlank;

/** Request to change the lifecycle status of a finding. */
public record FindingStatusDTO(@NotBlank String status) {
}
