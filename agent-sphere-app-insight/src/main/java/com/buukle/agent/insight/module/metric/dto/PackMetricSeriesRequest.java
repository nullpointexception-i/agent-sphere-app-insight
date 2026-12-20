package com.buukle.agent.insight.module.metric.dto;

import java.util.List;

/** Request for a metric value series across periods. */
public record PackMetricSeriesRequest(String packCode, List<String> periods, Long resultId) {
}
