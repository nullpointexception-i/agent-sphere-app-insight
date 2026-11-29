package com.buukle.agent.insight.module.datasource.enums;

/** Lifecycle of one uploaded workbook inside a batch. */
public enum ImportFileStatus {
    PENDING,
    RUNNING,
    SUCCEEDED,
    PARTIAL,
    FAILED;

    public boolean terminal() {
        return this == SUCCEEDED || this == PARTIAL || this == FAILED;
    }
}
