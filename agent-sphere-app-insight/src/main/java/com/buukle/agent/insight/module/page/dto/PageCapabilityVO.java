package com.buukle.agent.insight.module.page.dto;

import java.util.List;

/** Runtime readiness for one pack page. */
public record PageCapabilityVO(
        String pageKey,
        boolean available,
        String requiredPack,
        List<String> requiredCapabilities,
        List<String> missing,
        String nextAction) {
}
