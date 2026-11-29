package com.buukle.agent.insight.module.datasource.enums;

/** Lifecycle of one upload batch. */
public enum ImportBatchStatus {
    PENDING,
    RUNNING,
    SUCCEEDED,
    PARTIAL,
    FAILED;

    public boolean terminal() {
        return this == SUCCEEDED || this == PARTIAL || this == FAILED;
    }
}
