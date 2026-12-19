package com.buukle.agent.insight.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/** Enable only for an AS deployment with explicit tenant, SSO and non-retention approval. */
@ConfigurationProperties(prefix = "insight.as.chapter")
public record AsChapterProperties(Long tenantId, String providerCode, String businessType,
                                  boolean identityConfirmed, boolean noRetentionConfirmed,
                                  @DefaultValue("45s") Duration timeout) {
}
