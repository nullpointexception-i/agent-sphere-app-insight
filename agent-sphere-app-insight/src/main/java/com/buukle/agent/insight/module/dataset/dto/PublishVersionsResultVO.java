package com.buukle.agent.insight.module.dataset.dto;

import java.util.List;

/** Aggregated result of a batch publish request. */
public record PublishVersionsResultVO(
        int published,
        int skipped,
        int failed,
        List<PublishVersionItemVO> items) {
}
