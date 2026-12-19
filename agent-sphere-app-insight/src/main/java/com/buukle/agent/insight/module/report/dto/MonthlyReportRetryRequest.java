package com.buukle.agent.insight.module.report.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Requests a retry for one or more failed chapters in the saved report. */
public record MonthlyReportRetryRequest(
        @NotNull @Size(min = 1, max = 64) List<@NotBlank String> sections) {
}
