package com.buukle.agent.insight.module.job.service;

import java.util.Set;

/** Frozen job status values stored in {@code insight_job.status}. */
public final class JobStatuses {

    public static final String QUEUED = "QUEUED";
    public static final String RUNNING = "RUNNING";
    public static final String SUCCEEDED = "SUCCEEDED";
    public static final String FAILED = "FAILED";
    public static final String CANCELLED = "CANCELLED";

    public static final Set<String> ACTIVE = Set.of(QUEUED, RUNNING);

    private JobStatuses() {
    }
}
