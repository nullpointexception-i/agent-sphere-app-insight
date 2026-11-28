package com.buukle.agent.insight.module.method.dto;

import java.util.List;

/** Structured outcome of applying a method to one dataset version. */
public record MethodRunVO(
        Long methodId,
        String methodName,
        Integer methodVersion,
        Long datasetVersionId,
        List<StepResult> steps,
        List<String> gaps) {

    public record StepResult(
            int index,
            String title,
            String status,
            String note) {
    }
}
