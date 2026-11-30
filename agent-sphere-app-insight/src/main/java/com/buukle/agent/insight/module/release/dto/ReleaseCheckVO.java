package com.buukle.agent.insight.module.release.dto;

import java.math.BigDecimal;
import java.util.List;

/** Pre-release reconciliation checks and metric impact for a dataset version. */
public record ReleaseCheckVO(
        Long releaseId,
        String period,
        String status,
        boolean passed,
        List<Check> checks,
        List<Impact> impacts) {

    public record Check(
            String check,
            boolean passed,
            String reason) {
    }

    public record Impact(
            String period,
            String metric,
            BigDecimal before,
            BigDecimal after) {
    }
}
