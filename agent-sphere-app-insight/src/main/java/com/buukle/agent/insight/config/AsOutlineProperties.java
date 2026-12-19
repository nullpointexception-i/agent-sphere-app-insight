package com.buukle.agent.insight.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** A separate AS resource and approval, never inferred from chapter generation. */
@ConfigurationProperties(prefix = "insight.as.outline")
public record AsOutlineProperties(String businessType, boolean noRetentionConfirmed) {
}
