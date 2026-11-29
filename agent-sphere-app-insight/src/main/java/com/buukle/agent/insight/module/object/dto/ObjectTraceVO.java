package com.buukle.agent.insight.module.object.dto;

import com.buukle.agent.insight.module.object.entity.InsightObjectLink;
import com.buukle.agent.insight.module.object.entity.InsightObjectRef;

import java.util.List;

/** One object plus its incoming and outgoing relations. */
public record ObjectTraceVO(
        InsightObjectRef object,
        List<InsightObjectLink> outgoing,
        List<InsightObjectLink> incoming) {
}
