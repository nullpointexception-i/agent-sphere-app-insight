package com.buukle.agent.insight.module.dataset.dto;

import java.util.List;

/** Available reporting periods for the current tenant. */
public record DatasetPeriodsVO(
        List<String> periods,
        String latest,
        List<DatasetPeriodVO> items) {
}
