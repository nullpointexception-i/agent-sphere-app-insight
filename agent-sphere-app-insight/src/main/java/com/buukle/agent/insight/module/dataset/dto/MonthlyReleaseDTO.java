package com.buukle.agent.insight.module.dataset.dto;

import java.util.List;

/** Zero denotes a reviewed month without a prior release. Carries must be explicit. */
public record MonthlyReleaseDTO(String period, Long baseVersionId, List<Long> ids, List<Long> carryIds) {}
