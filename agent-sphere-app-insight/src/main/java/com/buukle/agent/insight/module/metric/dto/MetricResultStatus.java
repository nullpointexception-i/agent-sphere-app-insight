package com.buukle.agent.insight.module.metric.dto;

/** Availability of a persisted metric or an unfilled reference in a report. */
public enum MetricResultStatus {
    COMPUTED,
    MISSING_INPUT,
    NOT_CALCULABLE,
    NOT_EXECUTED
}
