package com.buukle.agent.insight.module.action.dto;

/** Updates the separated decision/execution/effect lifecycle. */
public record ActionLifecycleDTO(
        String decisionStatus,
        String executionStatus,
        String effectStatus) {
}
