package com.buukle.agent.insight.module.report.dto;

import jakarta.validation.constraints.NotBlank;

/** Moves a report through the review/publish workflow. */
public record ReportReviewDTO(@NotBlank String status) {
}
