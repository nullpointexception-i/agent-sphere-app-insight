package com.buukle.agent.insight.module.audit.service;

import java.util.Set;

/** Frozen audit action values stored in {@code insight_audit_log.action}. */
public final class AuditActions {

    public static final String IMPORT = "IMPORT";
    public static final String RULE_SCAN = "RULE_SCAN";
    public static final String FINDING_STATUS = "FINDING_STATUS";
    public static final String ACTION_CREATE = "ACTION_CREATE";
    public static final String ACTION_STATUS = "ACTION_STATUS";
    public static final String REPORT_CREATE = "REPORT_CREATE";
    public static final String REPORT_RETRY = "REPORT_RETRY";
    public static final String QUALITY_CHECK = "QUALITY_CHECK";
    public static final String JDBC_REGISTER = "JDBC_REGISTER";
    public static final String JDBC_SYNC = "JDBC_SYNC";
    public static final String JOB_CREATE = "JOB_CREATE";
    public static final String JOB_CANCEL = "JOB_CANCEL";
    public static final String DATASET_PUBLISH = "DATASET_PUBLISH";
    public static final String SCENARIO_SAVE = "SCENARIO_SAVE";
    public static final String BUDGET_SAVE = "BUDGET_SAVE";
    public static final String BUDGET_STATUS = "BUDGET_STATUS";

    public static final Set<String> ALL = Set.of(IMPORT, RULE_SCAN, FINDING_STATUS,
            ACTION_CREATE, ACTION_STATUS,
            REPORT_CREATE, REPORT_RETRY, QUALITY_CHECK, JDBC_REGISTER, JDBC_SYNC, JOB_CREATE, JOB_CANCEL,
            DATASET_PUBLISH, SCENARIO_SAVE, BUDGET_SAVE, BUDGET_STATUS);

    private AuditActions() {
    }
}
