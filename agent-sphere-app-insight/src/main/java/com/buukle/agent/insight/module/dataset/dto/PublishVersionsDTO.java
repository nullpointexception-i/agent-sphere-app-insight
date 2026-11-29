package com.buukle.agent.insight.module.dataset.dto;

import java.util.List;

/** Batch publish request carrying dataset version ids. */
public record PublishVersionsDTO(List<Long> ids) {
}
