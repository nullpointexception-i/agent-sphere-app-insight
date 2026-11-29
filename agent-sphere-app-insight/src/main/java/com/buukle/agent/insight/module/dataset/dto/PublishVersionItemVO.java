package com.buukle.agent.insight.module.dataset.dto;

/** Outcome of one dataset version publish attempt. */
public record PublishVersionItemVO(
        Long id,
        String status,
        String message) {
}
