package com.buukle.agent.insight.module.trace.dto;

import java.math.BigDecimal;

/** One dataset row returned by the trace search. */
public record TraceRowVO(
        Integer rowNo,
        String data) {
}
