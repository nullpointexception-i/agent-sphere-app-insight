package com.buukle.agent.insight.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/** A separate AS resource and retention approval, never inferred from chapter generation. */
@ConfigurationProperties(prefix = "insight.as.outline")
public record AsOutlineProperties(String businessType, boolean retentionAccepted,
                                  @DefaultValue("45s") Duration timeout) {
}