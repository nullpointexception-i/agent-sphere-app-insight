package com.buukle.agent.insight.module.report.dto;

import java.util.Collections;
import java.util.List;

/** Server-side report readiness for the review and publication workflow. */
public record ReportReviewVO(
        Long reportId,
        String generationStatus,
        String reviewStatus,
        String decision,
        boolean hasValidFacts,
        boolean canSubmitReview,
        boolean canPublish,
        List<ChapterReview> chapters,
        List<String> blockingReasons) {

    public ReportReviewVO {
        chapters = chapters == null ? Collections.emptyList() : List.copyOf(chapters);
        blockingReasons = blockingReasons == null ? Collections.emptyList() : List.copyOf(blockingReasons);
    }

    public enum Decision {
        READY,
        DRAFT_ONLY,
        PROCESSING,
        BLOCKED
    }

    public record ChapterReview(
            String section,
            String status,
            List<String> requiredMetricCodes,
            List<String> missingMetricCodes,
            String reason,
            String remediation) {

        public ChapterReview {
            requiredMetricCodes = requiredMetricCodes == null
                    ? Collections.emptyList() : List.copyOf(requiredMetricCodes);
            missingMetricCodes = missingMetricCodes == null
                    ? Collections.emptyList() : List.copyOf(missingMetricCodes);
        }
    }
}
