package com.buukle.agent.insight.module.job.service;

import java.util.Set;

/** Frozen job type values stored in {@code insight_job.type}. */
public final class JobTypes {

    public static final String FINDING_SCAN = "FINDING_SCAN";
    public static final String REPORT_BUILD = "REPORT_BUILD";
    // Internal only: never accepted by the generic job submission endpoint.
    public static final String MONTHLY_REPORT = "MONTHLY_REPORT";
    public static final String JDBC_SYNC = "JDBC_SYNC";
    public static final String EXCEL_IMPORT = "EXCEL_IMPORT";

    public static final Set<String> ALL = Set.of(FINDING_SCAN, REPORT_BUILD, JDBC_SYNC, EXCEL_IMPORT);

    private JobTypes() {
    }
}
